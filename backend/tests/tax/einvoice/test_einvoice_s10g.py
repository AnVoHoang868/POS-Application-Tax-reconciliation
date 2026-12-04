"""S10g (ADR-M11-0002 8.1 row S10g, D-0002-17): reconciliation with SePay, files through the proxy, `GET /usage`.

Real PostgreSQL, the real `SepayEinvoiceProvider`, a fake SePay (`ListingSepay`: FakeSepay with a paged `GET /v1/invoices`).
Documents are made the real way (sale, scanner, worker) and then, where a scenario needs a particular figure or date, the
stored columns are changed with SQL. Time is injected into the worker; the fake never sleeps."""
from __future__ import annotations

import base64
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone

import httpx
import pytest
import pytest_asyncio

from app.core.errors import AppError
from app.modules.tax.collector.einvoice_issued_source import IssuedDocument
from app.modules.tax.einvoice import files, reconciliation, usage
from app.modules.tax.einvoice.provider import ProviderContext, ProviderTransient
from app.modules.tax.einvoice.sepay import provider as sepay_provider
from app.modules.tax.einvoice.secrets import SecretValue, SepayCredentials
from app.modules.tax.einvoice.sepay.client import MAX_FILE_BYTES, SepayClient
from app.services.ledger import VN_TZ
from tests.helpers import db_execute, ready_staff
from tests.tax.einvoice.einvoice_helpers import einvoice_columns, shop_with_tax_code, utcnow
from tests.tax.einvoice.sepay_fake import BASE as BASE_URL
from tests.tax.einvoice.sepay_fake import CLIENT_ID, CLIENT_SECRET, FakeSepay, error_body, json_response
from tests.tax.einvoice.test_einvoice_sepay_worker import (
    World, connect, drain, only_reference, outbox_rows, queue,
)

BASE = "/api/v1/tax/einvoices"


@dataclass
class ListingSepay(FakeSepay):
    """FakeSepay whose `GET /v1/invoices` pages through `listing` (`page_size` items a page) and can be made to fail."""
    listing: list = field(default_factory=list)
    page_size: int = 2
    list_failure: httpx.Response | None = None
    download_override: object = None

    def _route(self, request: httpx.Request, body):
        if request.method == "GET" and request.url.path == "/v1/invoices":
            auth = request.headers.get("authorization", "")
            if not auth.startswith("Bearer ") or auth[7:] not in self._valid_tokens:
                return json_response(401, error_body("TOKEN_EXPIRED", "Token hết hạn"))
            if self.list_failure is not None:
                return self.list_failure
            page = int(request.url.params.get("page", 1))
            chunk = self.listing[(page - 1) * self.page_size: page * self.page_size]
            pages = max(1, -(-len(self.listing) // self.page_size))
            return json_response(200, {"success": True, "data": chunk,
                                       "pagination": {"current_page": page, "total_pages": pages}})
        if self.download_override is not None and request.url.path.endswith("/download"):
            return self.download_override(request)
        return super()._route(request, body)


def now_vn_text(delta: timedelta = timedelta()) -> str:
    return (utcnow() + delta).astimezone(VN_TZ).strftime("%Y-%m-%d %H:%M:%S")


def manual(ref: str, total: int = 50_000, **extra) -> dict:
    return {"reference_code": ref, "source": "manual", "document_type": 2, "status": "issued", "total_amount": str(total),
            "issued_date": now_vn_text(), **extra}


def quarter_params() -> dict:
    today = utcnow()
    return {"tax_year": today.year, "quarter": (today.month - 1) // 3 + 1}


@pytest_asyncio.fixture
async def world(session_factory):
    instance = World(session_factory, ListingSepay())
    yield instance
    await instance.close()


async def issued_document(client, shop, session_factory, world) -> str:
    """One sale of 100 000 turned into an ISSUED SePay e-invoice. Returns the e-invoice id."""
    await connect(shop, session_factory, world.fake)
    await db_execute("UPDATE einvoice_provider_configs SET config_json = '{\"tax_code_check\": {\"status\": \"VERIFIED\"}}'::jsonb WHERE store_id = :s", s=shop["store_id"])   # these tests count provider calls: the MST check has its own tests
    await queue(client, shop, session_factory)
    sent = utcnow() + timedelta(seconds=1)
    await drain(world, shop, sent)
    (row,) = await outbox_rows(shop)
    world.fake.succeed(only_reference(world.fake))
    assert (await drain(world, shop, row["next_attempt_at"] + timedelta(seconds=1))).done == 1
    (einvoice,) = await db_execute("SELECT id FROM invoice_einvoices WHERE store_id = :s", s=shop["store_id"])
    return str(einvoice[0])


def pdf_payload(content: bytes = b"%PDF-1.4 hoa don") -> dict:
    return {"file_type": "pdf", "file_name": "hoadon.pdf", "content": base64.b64encode(content).decode()}


async def get_reconciliation(client, shop, **kwargs):
    return await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=quarter_params(), **kwargs)


# ======================================================================================== reconciliation (D-0002-17)

async def test_a_matching_sepay_document_leaves_no_item_and_the_total_is_the_stored_one(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await issued_document(client, shop, session_factory, world)

    res = await get_reconciliation(client, shop)

    body = res.json()
    assert res.status_code == 200, res.text
    assert body["items"] == [] and body["pos_revenue"] == 100_000 and body["einvoice_total"] == 100_000
    assert body["difference"] == 0 and body["truncated"] is False
    listed = [s for s in world.fake.seen if s.path == "/v1/invoices"]
    assert [s.params.get("source") for s in listed] == ["manual"]            # only hand-made invoices are read from SePay


async def test_amount_mismatch_uses_the_total_sepay_confirmed(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await issued_document(client, shop, session_factory, world)
    await db_execute("UPDATE invoice_einvoices SET provider_total_amount = 90000 WHERE store_id = :s", s=shop["store_id"])

    body = (await get_reconciliation(client, shop)).json()

    (item,) = body["items"]
    assert item["reason"] == "AMOUNT_MISMATCH" and item["pos_amount"] == 100_000 and item["provider_amount"] == 90_000
    assert item["invoice_code"] and item["provider_ref"] == only_reference(world.fake)
    assert body["einvoice_total"] == 90_000 and body["difference"] == 10_000


async def test_hand_made_documents_of_the_quarter_are_provider_only_and_other_documents_are_not(
        client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await issued_document(client, shop, session_factory, world)
    world.fake.listing = [
        manual("man-1", 50_000),
        manual("man-old", 70_000, issued_date="2020-01-15 09:00:00"),             # another period
        manual("man-draft", 20_000, status="draft"),                              # never issued
        manual("man-replaced", 10_000, status="replaced"),                        # its replacement counts instead
        {**manual("api-1", 30_000), "source": "api"},                             # the server ignored the filter
        manual("man-2", 25_000),
    ]
    world.fake.page_size = 2

    body = (await get_reconciliation(client, shop)).json()

    only = sorted((i for i in body["items"] if i["reason"] == "PROVIDER_ONLY"), key=lambda i: i["provider_ref"])
    assert [(i["provider_ref"], i["provider_amount"], i["pos_amount"]) for i in only] == [
        ("man-1", 50_000, None), ("man-2", 25_000, None)]
    assert body["einvoice_total"] == 100_000 + 75_000 and body["difference"] == -75_000 and body["truncated"] is False
    pages = [s.params["page"] for s in world.fake.seen if s.path == "/v1/invoices"]
    assert pages == ["1", "2", "3"]


async def test_a_listed_document_the_pos_already_knows_is_not_counted_twice(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await issued_document(client, shop, session_factory, world)
    world.fake.listing = [manual(only_reference(world.fake), 100_000)]

    body = (await get_reconciliation(client, shop)).json()

    assert body["items"] == [] and body["einvoice_total"] == 100_000


async def test_late_issued_lists_a_document_issued_on_a_later_day_than_the_sale(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await issued_document(client, shop, session_factory, world)
    await db_execute("UPDATE invoice_einvoices e SET issued_at = i.completed_at FROM invoices i "
                     "WHERE e.invoice_id = i.id AND e.store_id = :s", s=shop["store_id"])
    assert (await get_reconciliation(client, shop)).json()["items"] == []        # same day: not late

    await db_execute("UPDATE invoice_einvoices e SET issued_at = i.completed_at + interval '2 days' FROM invoices i "
                     "WHERE e.invoice_id = i.id AND e.store_id = :s", s=shop["store_id"])
    body = (await get_reconciliation(client, shop)).json()

    (item,) = body["items"]
    assert item["reason"] == "LATE_ISSUED" and item["provider_amount"] == 100_000 and item["pos_amount"] == 100_000
    assert body["einvoice_total"] == 100_000 and body["difference"] == 0         # the total does not change


async def test_a_sale_without_an_issued_document_is_still_not_issued(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)

    body = (await get_reconciliation(client, shop)).json()

    assert [i["reason"] for i in body["items"]] == ["NOT_ISSUED"] and body["einvoice_total"] == 0
    assert body["difference"] == 100_000


async def test_a_cut_provider_list_says_truncated_and_claims_no_total(client, shop, session_factory, world, use_provider, monkeypatch):
    use_provider(world.provider)
    monkeypatch.setattr(sepay_provider, "MAX_LIST_PAGES", 2)
    await issued_document(client, shop, session_factory, world)
    world.fake.page_size = 1
    world.fake.listing = [manual(f"man-{i}", 1000) for i in range(5)]

    body = (await get_reconciliation(client, shop)).json()

    assert body["truncated"] is True and body["einvoice_total"] is None and body["difference"] is None
    assert len([s for s in world.fake.seen if s.path == "/v1/invoices"]) == 2        # it stopped at the page limit


async def test_a_provider_that_cannot_be_read_gives_503(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await issued_document(client, shop, session_factory, world)
    world.fake.list_failure = json_response(500, error_body("INTERNAL"))

    res = await get_reconciliation(client, shop)

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE", res.text


async def test_a_listed_amount_that_cannot_be_read_gives_503_not_a_wrong_total(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await issued_document(client, shop, session_factory, world)
    world.fake.listing = [manual("man-1", 1000, total_amount="abc")]

    res = await get_reconciliation(client, shop)

    assert res.status_code == 503, res.text


async def test_no_transaction_is_open_while_the_list_is_read(client, shop, session_factory, world, use_provider):
    seen: list[int] = []

    class Probe:
        capabilities = world.provider.capabilities

        async def list_manual_documents(self, ctx, start, end):
            rows = await db_execute("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                                    "AND state LIKE 'idle in transaction%'")
            seen.append(rows[0][0])
            return sepay_provider.ManualDocuments([], False)

    await issued_document(client, shop, session_factory, world)
    use_provider(Probe())

    res = await get_reconciliation(client, shop)

    assert res.status_code == 200 and seen == [0]


# ---- pure parts (no database): signs, mismatch, lateness, listing rules

def doc(kind="ORIGINAL", amount=100_000, provider=100_000, pos_at=None, issued_at=None, ref="r1") -> IssuedDocument:
    at = pos_at or datetime(2026, 11, 3, 3, 0, tzinfo=timezone.utc)
    return IssuedDocument(uuid.uuid4(), uuid.uuid4(), kind, "HD1", at, amount, provider, ref, issued_at or at)


def test_adjustments_count_negative_whatever_sign_sepay_reports():
    for provider_total in (-30_000, 30_000):
        total, items = reconciliation._sepay_local([doc(), doc("ADJUSTMENT", -30_000, provider_total, ref="r2")])
        assert total == 70_000 and items == []


def test_the_signed_provider_amount_is_shown_with_the_pos_convention():
    _total, items = reconciliation._sepay_local([doc("ADJUSTMENT", -30_000, 25_000)])
    (item,) = items
    assert item["reason"] == "AMOUNT_MISMATCH" and item["pos_amount"] == -30_000 and item["provider_amount"] == -25_000


def test_a_document_without_a_provider_total_counts_with_the_amount_sent_and_never_mismatches():
    total, items = reconciliation._sepay_local([doc(provider=None)])
    assert total == 100_000 and items == []


def test_lateness_is_by_vietnam_day():
    sale = datetime(2026, 11, 3, 16, 30, tzinfo=timezone.utc)            # 23:30 on the 3rd in Vietnam
    same_day = sale + timedelta(minutes=20)                               # 23:50, still the 3rd
    next_day = sale + timedelta(minutes=40)                               # 00:10 on the 4th
    assert reconciliation._sepay_local([doc(pos_at=sale, issued_at=same_day)])[1] == []
    (item,) = reconciliation._sepay_local([doc(pos_at=sale, issued_at=next_day)])[1]
    assert item["reason"] == "LATE_ISSUED"


def test_a_manual_document_known_to_the_pos_is_left_to_the_local_count():
    docs = [{"provider_ref": "a", "total_amount": 10}, {"provider_ref": "b", "total_amount": 20}]
    total, items = reconciliation._manual_items(docs, {"a": 10})
    assert total == 20 and [i["provider_ref"] for i in items] == ["b"]


@pytest.mark.parametrize("document_type, sepay_total, expected", [
    (2, 50_000, 50_000), (2, -50_000, 50_000),        # new invoice: positive
    (4, 50_000, 50_000),                              # replacement: positive (the replaced one is dropped)
    (6, 50_000, 50_000), (6, -50_000, 50_000),        # increase adjustment: positive
    (7, 50_000, -50_000), (7, -50_000, -50_000),      # decrease adjustment: NEGATIVE whatever sign SePay lists
    (8, 50_000, None),                                # information adjustment: no money
    (9, 50_000, 50_000), (9, -50_000, -50_000),       # increase/decrease: SePay's sign is kept [XÁC MINH]
    (10, 50_000, 50_000),                             # adjusted original: counts in full
    (5, 50_000, None), (3, 50_000, None), (1, 50_000, None),    # replaced, deleted, draft: left out
    (None, -4_000, -4_000), (99, 7_000, 7_000),       # unknown type: the sign SePay gave
])
def test_a_hand_made_document_is_signed_by_its_document_type(document_type, sepay_total, expected):
    assert sepay_provider.mapping.signed_manual_total(document_type, sepay_total) == expected


async def test_the_listing_signs_each_document_type_and_still_filters_by_status(session_factory, ctx):
    fake = ListingSepay(listing=[
        manual("t2", 100_000, document_type=2),
        manual("t7", 30_000, document_type=7),                       # decrease: listed with a positive total
        manual("t10", 80_000, document_type=10),                     # the adjusted original (status issued)
        manual("t8", 5_000, document_type=8),
        manual("t5", 40_000, document_type=5, status="issued"),      # replaced, even when the status says issued
        manual("t3", 10_000, document_type=3),
        manual("t1", 20_000, document_type=1),
        manual("t4", 60_000, document_type=4),
        manual("t10-gone", 1_000, document_type=10, status="cancelled"),
    ], page_size=20)
    provider = await seeded_provider(session_factory, fake, ctx.store_id)
    try:
        result = await provider.list_manual_documents(ctx, utcnow() - timedelta(days=1), utcnow() + timedelta(days=1))
    finally:
        await provider.aclose()

    assert {d["provider_ref"]: d["total_amount"] for d in result.documents} == {
        "t2": 100_000, "t7": -30_000, "t10": 80_000, "t4": 60_000}
    assert sum(d["total_amount"] for d in result.documents) == 210_000


async def test_a_hand_made_decrease_adjustment_lowers_the_quarter_total(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await issued_document(client, shop, session_factory, world)
    world.fake.listing = [manual("man-sale", 50_000, document_type=2), manual("man-return", 20_000, document_type=7)]
    world.fake.page_size = 10

    body = (await get_reconciliation(client, shop)).json()

    amounts = {i["provider_ref"]: i["provider_amount"] for i in body["items"] if i["reason"] == "PROVIDER_ONLY"}
    assert amounts == {"man-sale": 50_000, "man-return": -20_000}
    assert body["einvoice_total"] == 100_000 + 50_000 - 20_000 and body["difference"] == -30_000


@pytest.fixture
def ctx():
    return ProviderContext(uuid.uuid4(), "SEPAY", "0100109106", provider_account_id="acc-1", sent_at=utcnow())


async def seeded_provider(session_factory, fake: ListingSepay, store_id: uuid.UUID):
    """A provider whose credentials loader answers the fake's dummy key for any store (no database row needed)."""
    async def loader(_store):
        return SepayCredentials(CLIENT_ID, SecretValue(CLIENT_SECRET))

    return sepay_provider.SepayEinvoiceProvider(SepayClient(BASE_URL, loader, transport=fake.transport(), max_rps=100_000))


async def test_the_listing_stops_on_a_page_that_brings_nothing_new(session_factory, ctx):
    class Stuck(ListingSepay):
        def _route(self, request, body):
            if request.url.path == "/v1/invoices":
                return json_response(200, {"success": True, "data": [manual("same")],
                                           "pagination": {"current_page": 1, "total_pages": 99}})
            return super()._route(request, body)

    fake = Stuck()
    provider = await seeded_provider(session_factory, fake, ctx.store_id)
    try:
        result = await provider.list_manual_documents(ctx, utcnow() - timedelta(days=1), utcnow() + timedelta(days=1))
    finally:
        await provider.aclose()

    assert [d["provider_ref"] for d in result.documents] == ["same"] and result.truncated is False
    assert len([s for s in fake.seen if s.path == "/v1/invoices"]) == 2


async def test_the_listing_keeps_the_sign_of_an_increase_decrease_adjustment_skips_undated_documents_and_falls_back_to_the_id(session_factory, ctx):
    fake = ListingSepay(listing=[
        manual("neg", -4000, document_type=9),
        {"id": 77, "source": "manual", "status": "issued", "total_amount": 9000, "issued_date": now_vn_text()},
        manual("nodate", 1, issued_date=None),
        {"source": "manual", "status": "issued", "total_amount": 1, "issued_date": now_vn_text()},      # no identity at all
    ], page_size=10)
    provider = await seeded_provider(session_factory, fake, ctx.store_id)
    try:
        result = await provider.list_manual_documents(ctx, utcnow() - timedelta(days=1), utcnow() + timedelta(days=1))
    finally:
        await provider.aclose()

    by_ref = {d["provider_ref"]: d for d in result.documents}
    assert set(by_ref) == {"neg", "77"} and by_ref["neg"]["total_amount"] == -4000 and by_ref["neg"]["document_type"] == 9
    assert by_ref["77"]["total_amount"] == 9000


async def test_a_listing_error_is_transient_not_data(session_factory, ctx):
    fake = ListingSepay(list_failure=json_response(502, error_body("BAD_GATEWAY")))
    provider = await seeded_provider(session_factory, fake, ctx.store_id)
    try:
        result = await provider.list_manual_documents(ctx, utcnow() - timedelta(days=1), utcnow() + timedelta(days=1))
    finally:
        await provider.aclose()
    assert isinstance(result, ProviderTransient)


# ======================================================================================================== files

async def test_pdf_and_xml_come_through_the_server_with_the_right_headers(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    einvoice_id = await issued_document(client, shop, session_factory, world)
    tracking = (await einvoice_columns(shop["store_id"]))[0]["tracking_code"]
    world.fake.file_payload = pdf_payload(b"%PDF-1.4 abc")

    pdf = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])
    world.fake.file_payload = {"file_type": "xml", "file_name": "hd.xml", "content": base64.b64encode(b"<HDon/>").decode()}
    xml = await client.get(f"{BASE}/{einvoice_id}/files/xml", headers=shop["admin"])

    assert pdf.status_code == 200 and pdf.content == b"%PDF-1.4 abc" and pdf.headers["content-type"] == "application/pdf"
    assert xml.status_code == 200 and xml.content == b"<HDon/>" and xml.headers["content-type"].startswith("application/xml")
    for res, suffix in ((pdf, ".pdf"), (xml, ".xml")):
        assert res.headers["cache-control"] == "no-store"
        assert res.headers["content-disposition"].startswith("attachment; filename=") and suffix in res.headers["content-disposition"]
        assert CLIENT_SECRET not in str(res.headers)
    downloads = [s for s in world.fake.seen if s.path.endswith("/download")]
    assert [(s.path, s.params["type"]) for s in downloads] == [(f"/v1/invoices/{tracking}/download", "pdf"),
                                                              (f"/v1/invoices/{tracking}/download", "xml")]


async def test_another_stores_document_and_an_unknown_id_are_404(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    einvoice_id = await issued_document(client, shop, session_factory, world)
    other = await shop_with_tax_code(client)
    world.fake.file_payload = pdf_payload()

    foreign = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=other["admin"])
    unknown = await client.get(f"{BASE}/{uuid.uuid4()}/files/pdf", headers=shop["admin"])

    assert foreign.status_code == 404 and unknown.status_code == 404
    assert [s for s in world.fake.seen if s.path.endswith("/download")] == []        # SePay was never asked


async def test_a_simulated_document_has_no_file(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    einvoice_id = await issued_document(client, shop, session_factory, world)
    await db_execute("UPDATE invoice_einvoices SET provider_code = 'MOCK', tax_authority_code = 'MOCK-1' WHERE store_id = :s",
                     s=shop["store_id"])

    res = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])

    assert res.status_code == 409 and res.json()["code"] == "EINVOICE_FILE_UNAVAILABLE", res.text
    assert [s for s in world.fake.seen if s.path.endswith("/download")] == []


async def test_a_document_not_issued_yet_has_no_file(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    (einvoice,) = await db_execute("SELECT id FROM invoice_einvoices WHERE store_id = :s", s=shop["store_id"])

    res = await client.get(f"{BASE}/{einvoice[0]}/files/xml", headers=shop["admin"])

    assert res.status_code == 409 and res.json()["code"] == "EINVOICE_FILE_UNAVAILABLE"


async def test_a_file_over_5_mb_is_503_even_when_it_fits_in_the_json_limit(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    einvoice_id = await issued_document(client, shop, session_factory, world)
    world.fake.file_payload = pdf_payload(b"x" * (5 * 1024 * 1024 + 1))

    res = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE", res.text


async def test_an_endless_answer_is_cut_and_not_read_into_memory(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    einvoice_id = await issued_document(client, shop, session_factory, world)
    total, chunk = 200 * 1024 * 1024, 64 * 1024

    class Endless(httpx.AsyncByteStream):
        sent = 0

        async def __aiter__(self):
            while self.sent < total:
                self.sent += chunk
                yield b"A" * chunk

    stream = Endless()
    world.fake.download_override = lambda request: httpx.Response(200, headers={"content-type": "application/json"}, stream=stream)

    res = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])

    assert res.status_code == 503, res.text
    assert stream.sent <= MAX_FILE_BYTES + 2 * chunk and stream.sent < total        # it stopped reading at the limit


async def test_a_file_sepay_does_not_have_is_404_and_a_failure_is_503(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    einvoice_id = await issued_document(client, shop, session_factory, world)

    world.fake.download_override = lambda request: json_response(404, error_body("FILE_NOT_FOUND"))
    missing = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])
    world.fake.download_override = lambda request: json_response(500, error_body("INTERNAL"))
    broken = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])
    world.fake.download_override = lambda request: json_response(200, {"success": True, "data": {"nothing": 1}})
    empty = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])

    assert missing.status_code == 404 and broken.status_code == 503 and empty.status_code == 503


async def test_files_need_a_provider_that_can_download_and_a_known_kind(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    einvoice_id = await issued_document(client, shop, session_factory, world)

    bad_kind = await client.get(f"{BASE}/{einvoice_id}/files/zip", headers=shop["admin"])
    use_provider(None)
    no_provider = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])

    assert bad_kind.status_code in (400, 422) and no_provider.status_code == 503


async def test_downloads_are_limited_per_store(client, shop, session_factory, world, use_provider, monkeypatch):
    use_provider(world.provider)
    monkeypatch.setattr(files, "FILE_CALLS", 2)
    einvoice_id = await issued_document(client, shop, session_factory, world)
    world.fake.file_payload = pdf_payload()

    codes = [(await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])).status_code for _ in range(3)]

    assert codes == [200, 200, 429]


async def test_no_transaction_is_open_while_the_file_is_downloaded(client, shop, session_factory, world, use_provider):
    seen: list[int] = []
    einvoice_id = await issued_document(client, shop, session_factory, world)

    class Probe:
        capabilities = world.provider.capabilities

        async def download(self, ctx, tracking_code, kind):
            rows = await db_execute("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                                    "AND state LIKE 'idle in transaction%'")
            seen.append(rows[0][0])
            return await world.provider.download(ctx, tracking_code, kind)

    use_provider(Probe())
    world.fake.file_payload = pdf_payload()

    res = await client.get(f"{BASE}/{einvoice_id}/files/pdf", headers=shop["admin"])

    assert res.status_code == 200 and seen == [0]


async def test_the_list_says_which_documents_have_files(client, shop, session_factory, world, use_provider, monkeypatch):
    use_provider(world.provider)
    monkeypatch.setattr("app.core.config.settings.EINVOICE_SEPAY_BASE_URL", "https://einvoice-api.sepay.vn")  # non-sandbox host
    einvoice_id = await issued_document(client, shop, session_factory, world)

    (item,) = (await client.get(BASE, headers=shop["admin"])).json()["items"]
    detail = (await client.get(f"{BASE}/{einvoice_id}", headers=shop["admin"])).json()

    for view in (item, detail):
        assert view["provider_code"] == "SEPAY" and view["is_simulated"] is False and view["files_available"] is True
    await db_execute("UPDATE invoice_einvoices SET status = 'FAILED' WHERE store_id = :s", s=shop["store_id"])
    # status FAILED here only to prove the flag follows the status
    again = (await client.get(f"{BASE}/{einvoice_id}", headers=shop["admin"])).json()
    assert again["files_available"] is False


# ======================================================================================================== usage

async def test_usage_returns_the_remaining_quota_and_caches_it_for_a_minute(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await connect(shop, session_factory, world.fake)
    world.fake.usage.update({"quota_remaining": 37})

    first = await client.get(f"{BASE}/usage", headers=shop["admin"])
    second = await client.get(f"{BASE}/usage", headers=shop["admin"])

    assert first.status_code == 200 and first.json()["quota_remaining"] == 37 and set(first.json()) == {"quota_remaining", "checked_at"}
    assert second.json() == first.json()
    assert world.fake.paths("GET").count("/v1/usage") == 1
    assert CLIENT_SECRET not in first.text


async def test_usage_asks_again_after_the_cache_expires_and_never_caches_a_failure(session_factory, shop, world):
    await connect(shop, session_factory, world.fake)
    store = uuid.UUID(shop["store_id"])
    t0 = utcnow()
    world.fake.usage.update({"quota_remaining": 5})
    async with session_factory() as db:
        assert (await usage.read_usage(db, store, world.provider, t0))["quota_remaining"] == 5
    world.fake.usage.update({"quota_remaining": 4})
    async with session_factory() as db:
        assert (await usage.read_usage(db, store, world.provider, t0 + timedelta(seconds=59)))["quota_remaining"] == 5
    async with session_factory() as db:
        fresh = await usage.read_usage(db, store, world.provider, t0 + timedelta(seconds=61))
    assert fresh["quota_remaining"] == 4 and fresh["checked_at"] == t0 + timedelta(seconds=61)

    usage.forget(store)
    world.fake.usage.pop("quota_remaining")
    async with session_factory() as db:
        with pytest.raises(AppError) as caught:
            await usage.read_usage(db, store, world.provider, t0 + timedelta(minutes=5))
    assert caught.value.status_code == 503 and caught.value.code == "EINVOICE_PROVIDER_UNAVAILABLE"


async def test_usage_is_503_when_sepay_is_down(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await connect(shop, session_factory, world.fake)
    world.fake.script.clear()
    original = world.fake._route

    def down(request, body):
        if request.url.path == "/v1/usage":
            return json_response(500, error_body("INTERNAL"))
        return original(request, body)
    world.fake._route = down

    res = await client.get(f"{BASE}/usage", headers=shop["admin"])

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE", res.text


async def test_usage_without_a_saved_key_is_422_and_a_mock_server_is_422(client, shop, session_factory, world, use_provider, fake):
    from tests.tax.einvoice.einvoice_helpers import register_sepay
    use_provider(world.provider)
    await register_sepay(shop["store_id"])                                  # registered, but no key saved

    no_key = await client.get(f"{BASE}/usage", headers=shop["admin"])
    use_provider(fake)
    not_sepay = await client.get(f"{BASE}/usage", headers=shop["admin"])

    assert no_key.status_code == 422 and no_key.json()["code"] == "EINVOICE_CREDENTIALS_REQUIRED"
    assert not_sepay.status_code == 422 and not_sepay.json()["code"] == "EINVOICE_PROVIDER_NOT_SEPAY"


# ======================================================================================== permissions and isolation

async def test_the_new_endpoints_follow_the_flags(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    einvoice_id = await issued_document(client, shop, session_factory, world)
    world.fake.file_payload = pdf_payload()
    world.fake.usage.update({"quota_remaining": 9})
    urls = [f"{BASE}/{einvoice_id}/files/pdf", f"{BASE}/usage"]
    viewer = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.view"]})
    manager = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.manage"]})
    plain = [await ready_staff(client, shop["admin"], role=role) for role in ("MANAGER", "STAFF")]

    for url in urls:
        for headers in (shop["admin"], viewer["headers"], manager["headers"]):
            res = await client.get(url, headers=headers)
            assert res.status_code == 200, (url, res.text)
        for member in plain:
            denied = await client.get(url, headers=member["headers"])
            assert denied.status_code == 403 and denied.json()["code"] == "PERMISSION_DENIED", (url, denied.text)
        assert (await client.get(url)).status_code == 401


async def test_usage_of_another_store_is_that_stores_own(client, shop, session_factory, world, use_provider):
    use_provider(world.provider)
    await connect(shop, session_factory, world.fake)
    other = await shop_with_tax_code(client)

    res = await client.get(f"{BASE}/usage", headers=other["admin"])

    assert res.status_code == 422 and res.json()["code"] == "EINVOICE_CREDENTIALS_REQUIRED"      # no key leaks across stores

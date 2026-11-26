"""S10c: `SepayEinvoiceProvider` + `SepayClient` against `FakeSepay` (ADR-M11-0002 3.3, 3.4, 4.3-4.7). No network, no DB."""
from __future__ import annotations

import asyncio
import base64
import copy
import logging
import uuid
from collections import deque
from datetime import datetime, timezone

import httpx
import pytest

from app.modules.tax.einvoice.provider import (
    ProviderAccepted, ProviderAccountBlocked, ProviderContext, ProviderOk, ProviderPending, ProviderRejected,
    ProviderTransient, ProviderUnknown,
)
from app.modules.tax.einvoice.secrets import SecretValue, SepayCredentials
from app.modules.tax.einvoice.sepay import mapping
from app.modules.tax.einvoice.sepay.client import RateLimiter, SepayClient
from app.modules.tax.einvoice.sepay.provider import SepayEinvoiceProvider
from tests.tax.einvoice.sepay_fake import (
    BASE, CLIENT_ID, CLIENT_SECRET, UNKNOWN_MESSAGE, FakeSepay, error_body, json_response,
)

SENT = datetime(2026, 11, 20, 3, 0, tzinfo=timezone.utc)          # 10:00 in Vietnam
STORE = uuid.uuid4()
CTX = ProviderContext(store_id=STORE, provider_code="SEPAY", registered_tax_code="0312345678", provider_account_id="acc-1",
                      template_code="2", invoice_series="C26TSE", sent_at=SENT)


class Clock:
    def __init__(self):
        self.now = 1000.0
        self.sleeps: list[float] = []

    def __call__(self) -> float:
        return self.now

    async def sleep(self, seconds: float) -> None:
        self.sleeps.append(seconds)
        self.now += seconds


def credentials(client_id=CLIENT_ID, secret=CLIENT_SECRET):
    calls = []

    async def load(store_id):
        calls.append(store_id)
        return SepayCredentials(client_id, SecretValue(secret))
    load.calls = calls
    return load


def make(fake: FakeSepay, *, clock: Clock | None = None, loader=None, max_rps: int = 1000):
    clock = clock or Clock()
    client = SepayClient(BASE, loader or credentials(), transport=fake.transport(), max_rps=max_rps,
                         clock=clock, sleep=clock.sleep)
    return SepayEinvoiceProvider(client), clock


def sale_doc(**changes) -> dict:
    doc = {
        "schema": "einvoice.v2", "kind": "ORIGINAL", "pos_invoice_id": str(uuid.uuid4()), "pos_invoice_code": "HD000123",
        "sold_at": "2026-11-20T03:00:00+00:00", "seller": {"name": "Cửa hàng", "address": "1 Phố", "tax_code": "0312345678"},
        "buyer": None,
        "lines": [
            {"line_no": 1, "line_type": "GOODS", "item_code": "SKU1", "name": "Nước ngọt", "unit": "lon",
             "quantity": "2.000", "unit_price": 12000, "gross_amount": 24000, "discount_amount": 0, "amount": 24000,
             "invoice_discount_share": 2000, "vat_reduced": False},
            {"line_no": 2, "line_type": "GOODS", "item_code": "SKU2", "name": "Táo (1,235 kg)", "unit": "kg",
             "quantity": "1.000", "unit_price": 30000, "gross_amount": 30000, "discount_amount": 0, "amount": 30000,
             "invoice_discount_share": 3000, "vat_reduced": False}],
        "invoice_discounts": [{"type": "VOUCHER", "amount": 5000}], "total_amount": 49000,
        "payment_methods": ["CASH", "VIETQR"], "payment_method": "TM/CK", "vat_reduction_note": None, "late_reason": None}
    doc.update(changes)
    return doc


def adjust_doc() -> dict:
    return {
        "schema": "einvoice.v2", "kind": "ADJUSTMENT", "pos_invoice_id": str(uuid.uuid4()), "pos_invoice_code": "HD000123",
        "pos_return_id": str(uuid.uuid4()), "pos_return_code": "TH000007", "sold_at": "2026-11-20T03:00:00+00:00",
        "seller": {"name": "Cửa hàng", "address": "1 Phố", "tax_code": "0312345678"}, "buyer": None,
        "lines": [{"line_no": 1, "line_type": "GOODS", "item_code": "SKU1", "name": "Nước ngọt", "unit": "lon",
                   "quantity": "1.000", "unit_price": 12000, "gross_amount": -12000, "discount_amount": 0, "amount": -12000,
                   "invoice_discount_share": 0, "vat_reduced": False}],
        "invoice_discounts": [], "total_amount": -12000, "reason": "Hàng bán bị trả lại"}


def ref() -> str:
    return str(uuid.uuid4())


# --- request mapping (4.3, 4.4, 4.6, 4.7) -------------------------------------------------------------------------------

def test_create_body_maps_every_field():
    reference = ref()

    body = mapping.build_create_body(CTX, sale_doc(), reference)

    assert body["provider_account_id"] == "acc-1" and body["template_code"] == "2" and body["invoice_series"] == "C26TSE"
    assert body["reference_code"] == reference and body["currency"] == "VND"
    assert body["is_draft"] is False                                   # a real boolean
    assert body["issued_date"] == "2026-11-20 10:00:00"               # the sending moment, Vietnam time
    assert body["payment_method"] == "TM/CK" and body["buyer"] == {"type": "personal", "name": "Khách lẻ"}  # retail customer (O-03)
    assert "seller_store_xid" not in body
    goods, merged, discount = body["items"]
    assert goods == {"line_number": 1, "line_type": 1, "item_code": "SKU1", "item_name": "Nước ngọt", "unit": "lon",
                     "quantity": 2, "unit_price": 12000, "before_discount_and_tax_amount": 24000, "discount_amount": 0}
    assert merged["quantity"] == 1 and merged["unit_price"] == 30000 and merged["item_name"] == "Táo (1,235 kg)"
    assert discount["line_type"] == 3 and discount["before_discount_and_tax_amount"] == 5000     # voucher
    assert all("tax_rate" not in item for item in body["items"])        # template 2 ignores it
    assert body["total_amount"] == 49000 and isinstance(body["total_amount"], int)
    assert body["notes"] == "Mã giao dịch POS: HD000123"


def test_amounts_are_whole_numbers_and_quantity_has_at_most_two_decimals():
    doc = sale_doc()
    doc["lines"][0]["quantity"] = "2.500"
    doc["lines"][0]["gross_amount"] = doc["lines"][0]["amount"] = 30000
    doc["lines"][0]["unit_price"] = 12000

    body = mapping.build_create_body(CTX, doc, ref())

    assert body["items"][0]["quantity"] == 2.5
    for item in body["items"]:
        assert isinstance(item["before_discount_and_tax_amount"], int) and isinstance(item["unit_price"], int) \
            if "unit_price" in item else True
    doc["lines"][0]["quantity"] = "2.345"                                # the document builder merges these lines
    with pytest.raises(mapping.MappingError):
        mapping.build_create_body(CTX, doc, ref())


def test_seller_store_xid_is_sent_only_when_chosen():
    body = mapping.build_create_body(CTX._replace(seller_store_xid="xid-1"), sale_doc(), ref())

    assert body["seller_store_xid"] == "xid-1"


def test_notes_keep_the_pos_code_and_the_late_note_while_the_vat_note_is_printed_on_info_lines():
    next_day = SENT.replace(day=21)

    body = mapping.build_create_body(CTX._replace(sent_at=next_day), sale_doc(vat_reduction_note="Đã giảm 20% thuế GTGT"), ref())

    assert body["notes"] == "Lập cho giao dịch ngày 20/11/2026 (HD000123); Mã giao dịch POS: HD000123"
    info = [item for item in body["items"] if item["line_type"] == 4]
    assert [i["item_name"] for i in info] == ["Đã giảm 20% thuế GTGT", "Lập cho giao dịch ngày 20/11/2026 (HD000123)"]
    assert [i["line_number"] for i in body["items"]] == [1, 2, 3, 4, 5]                # numbering continues
    assert all(set(i) == {"line_number", "line_type", "item_name"} for i in info)        # text only, no money
    assert body["total_amount"] == 49000 and body["issued_date"] == "2026-11-21 10:00:00"
    long = mapping.build_create_body(CTX, sale_doc(vat_reduction_note="x" * 400), ref())
    assert len(long["notes"]) <= 255


def test_a_long_note_is_split_into_info_lines_of_at_most_200_characters():
    text = " ".join(["từ"] * 150)                                                          # 599 characters

    body = mapping.build_create_body(CTX, sale_doc(vat_reduction_note=text), ref())

    info = [item["item_name"] for item in body["items"] if item["line_type"] == 4]
    assert len(info) == 3 and all(0 < len(piece) <= 200 for piece in info)
    assert " ".join(info) == text                                                          # nothing lost, split at spaces
    assert [piece for piece in mapping.info_texts("y" * 450)] == ["y" * 200, "y" * 200, "y" * 50]    # no space: hard cut
    assert mapping.info_texts(None) == [] and mapping.info_texts("  ") == []


def test_no_info_lines_without_a_note_and_the_replace_body_prints_them_too():
    assert all(item["line_type"] != 4 for item in mapping.build_create_body(CTX, sale_doc(), ref())["items"])

    replace = mapping.build_replace_body(CTX, ref(), sale_doc(vat_reduction_note="Đã giảm 20%"), ref())

    assert [i["item_name"] for i in replace["items"] if i["line_type"] == 4] == ["Đã giảm 20%"]


def test_replace_info_lines_can_be_switched_off_and_the_vat_note_then_goes_to_notes(monkeypatch):
    monkeypatch.setattr(mapping, "REPLACE_INFO_LINES", False)

    replace = mapping.build_replace_body(CTX, ref(), sale_doc(vat_reduction_note="Đã giảm 20%"), ref())

    assert all(item["line_type"] != 4 for item in replace["items"])
    assert replace["notes"].startswith("Đã giảm 20%")


def test_adjust_prints_its_late_note_as_an_info_line_and_keeps_notes_short(monkeypatch):
    next_day = SENT.replace(day=21)

    body = mapping.build_adjust_body(CTX._replace(sent_at=next_day), ref(), adjust_doc(), ref())      # verified on sandbox 2026-11-23

    assert [i["line_type"] for i in body["items"]] == [1, 4] and body["total_amount"] == 12000
    assert "Lập cho giao dịch ngày" in body["notes"] and len(body["notes"]) <= 255
    monkeypatch.setattr(mapping, "ADJUST_INFO_LINES", False)
    plain = mapping.build_adjust_body(CTX._replace(sent_at=next_day), ref(), adjust_doc(), ref())
    assert all(item["line_type"] != 4 for item in plain["items"])


def test_a_goods_line_without_sku_gets_a_fallback_item_code_never_empty():
    doc = sale_doc()
    doc["lines"][0]["item_code"] = ""
    doc["lines"][1]["item_code"] = None
    doc["lines"].append({**doc["lines"][0], "line_no": 3, "item_code": "  "})

    body = mapping.build_create_body(CTX, doc, ref())

    codes = [i["item_code"] for i in body["items"] if i["line_type"] == 1]
    assert codes == ["SP001", "SP002", "SP003"]
    missing = sale_doc()
    del missing["lines"][0]["item_code"]
    assert mapping.build_create_body(CTX, missing, ref())["items"][0]["item_code"] == "SP001"
    assert mapping.build_adjust_body(CTX, ref(), {**adjust_doc(), "lines": [{**adjust_doc()["lines"][0], "item_code": ""}]},
                                     ref())["items"][0]["item_code"] == "SP001"
    assert mapping.build_create_body(CTX, sale_doc(), ref())["items"][0]["item_code"] == "SKU1"      # a real SKU is kept


async def test_sepay_rejects_an_empty_item_code_so_the_fallback_is_what_lets_the_invoice_through():
    fake = FakeSepay()
    provider, _ = make(fake)
    doc = sale_doc()
    doc["lines"][0]["item_code"] = ""

    accepted = await provider.issue(CTX, doc, ref())

    assert isinstance(accepted, ProviderAccepted)
    sent = fake.seen[-1].json
    assert sent["items"][0]["item_code"] == "SP001"
    # the fake itself refuses what the old mapping sent (item_code "")
    response = fake._submit("create", {**sent, "reference_code": ref(), "items": [{**sent["items"][0], "item_code": ""}]})
    assert response.status_code == 400 and b"item_code" in response.content

def test_payment_method_defaults_to_khac_when_the_document_has_none():
    doc = sale_doc()
    del doc["payment_method"]

    assert mapping.build_create_body(CTX, doc, ref())["payment_method"] == "KHAC"


def test_adjust_body_is_a_decrease_of_the_original_without_payment_method():
    original = ref()

    body = mapping.build_adjust_body(CTX, original, adjust_doc(), ref())

    assert body["original_invoice_reference_code"] == original and body["adjustment_type"] == "decrease"
    assert "payment_method" not in body and "buyer" not in body
    assert body["items"][0]["quantity"] == 1 and body["items"][0]["before_discount_and_tax_amount"] == 12000
    assert body["total_amount"] == 12000
    assert body["notes"] == "Điều chỉnh giảm do hàng bán bị trả lại, phiếu TH000007"


def test_mapping_needs_the_sending_moment_and_the_account_setup():
    with pytest.raises(ValueError):
        mapping.build_create_body(CTX._replace(sent_at=None), sale_doc(), ref())
    with pytest.raises(mapping.ConfigIncomplete):
        mapping.build_create_body(CTX._replace(template_code=None), sale_doc(), ref())


# --- sending --------------------------------------------------------------------------------------------------------

async def test_issue_is_accepted_with_a_tracking_code_and_uses_one_token_for_many_calls():
    fake = FakeSepay()
    provider, _ = make(fake)

    first = await provider.issue(CTX, sale_doc(), ref())
    second = await provider.issue(CTX, sale_doc(), ref())

    assert isinstance(first, ProviderAccepted) and first.tracking_code == "trk-0001"
    assert isinstance(second, ProviderAccepted)
    assert fake.token_calls == 1                                       # cached for both calls
    sent = [s for s in fake.seen if s.path == "/v1/invoices/create"]
    assert len(sent) == 2 and sent[0].authorization.startswith("Bearer tok-1-")
    assert sent[0].json["reference_code"] == first.reference_code
    await provider.aclose()


async def test_check_goes_pending_pending_success_with_retry_hint_then_issued():
    fake = FakeSepay()
    provider, _ = make(fake)
    reference = ref()
    accepted = await provider.issue(CTX, sale_doc(), reference)

    pending = await provider.check(CTX, "ISSUE", accepted.tracking_code)
    again = await provider.check(CTX, "ISSUE", accepted.tracking_code)
    fake.succeed(reference)
    done = await provider.check(CTX, "ISSUE", accepted.tracking_code)

    assert pending == again == ProviderPending(next_check_at=datetime(2026, 11, 20, 3, 0, 30, tzinfo=timezone.utc))
    assert done == ProviderOk(status="ISSUED", provider_ref=reference, series="C26TSE", number=1, tax_authority_code=None,
                              issued_at=datetime(2026, 11, 20, 3, 0, 5, tzinfo=timezone.utc), total_amount=49000)


async def test_adjust_check_follows_the_tracking_url_sepay_returned():
    fake = FakeSepay()
    provider, _ = make(fake)
    reference = ref()
    accepted = await provider.adjust(CTX, ref(), adjust_doc(), reference)

    await provider.check(CTX, "ADJUST", accepted.tracking_code)

    assert fake.paths("GET")[-1] == f"/v1/invoices/check-adjust/check/{accepted.tracking_code}"   # exactly the given URL
    assert fake.documents[reference].operation == "adjust"


async def test_check_falls_back_to_the_composed_path_after_a_restart_and_for_replace():
    fake = FakeSepay()
    first, _ = make(fake)
    accepted = await first.issue(CTX, sale_doc(), ref())
    restarted, _ = make(fake)                                          # in-memory tracking URLs are gone

    await restarted.check(CTX, "ISSUE", accepted.tracking_code)
    await restarted.check(CTX, "ADJUST", accepted.tracking_code)       # the fake serves any path with /check/
    await restarted.check(CTX, "REPLACE", accepted.tracking_code)

    assert fake.paths("GET")[-3:] == [f"/v1/invoices/{op}/check/{accepted.tracking_code}" for op in ("create", "adjust", "replace")]
    assert isinstance(await restarted.check(CTX, "ERROR_NOTICE", "x"), ProviderRejected)


async def test_a_tracking_url_on_another_host_is_never_called():
    fake = FakeSepay(foreign_tracking_host=True)
    provider, _ = make(fake)
    accepted = await provider.issue(CTX, sale_doc(), ref())

    result = await provider.check(CTX, "ISSUE", accepted.tracking_code)

    assert isinstance(result, ProviderPending)
    assert {s.host for s in fake.seen} == {"einvoice-api-sandbox.sepay.vn"}
    assert fake.paths("GET")[-1] == f"/v1/invoices/create/check/{accepted.tracking_code}"      # composed instead


@pytest.mark.parametrize("message, expected", [
    (UNKNOWN_MESSAGE, "unknown"),
    ("Kết quả chưa xác nhận, vui lòng liên hệ", "unknown"),            # other wording that says "chưa xác nhận"
    ("Tài khoản đã hết hạn ngạch phát hành", "quota"),
    ("Mã số thuế người mua không hợp lệ", "failed"),
])
async def test_failed_documents_are_unknown_quota_or_rejected(message, expected):
    fake = FakeSepay()
    provider, _ = make(fake)
    reference = ref()
    accepted = await provider.issue(CTX, sale_doc(), reference)
    fake.fail(reference, message)

    result = await provider.check(CTX, "ISSUE", accepted.tracking_code)

    if expected == "unknown":
        assert isinstance(result, ProviderUnknown)
    elif expected == "quota":
        assert result == ProviderAccountBlocked("QUOTA_EXHAUSTED", message, document_failed=True)   # the document itself failed
    else:
        assert result == ProviderRejected("PROVIDER_FAILED", message)


async def test_success_with_a_status_that_is_not_issued_keeps_polling_and_unknown_state_is_transient():
    fake = FakeSepay()
    provider, _ = make(fake)
    accepted = await provider.issue(CTX, sale_doc(), ref())
    fake.check_script["*"] = deque([
        json_response(200, {"data": {"status": "Success", "invoice": {"status": "draft", "reference_code": "r"}}}),
        json_response(200, {"data": {"status": "Weird"}}),
        json_response(200, {"data": {"status": "Success"}}),
    ])

    assert isinstance(await provider.check(CTX, "ISSUE", accepted.tracking_code), ProviderPending)
    assert isinstance(await provider.check(CTX, "ISSUE", accepted.tracking_code), ProviderTransient)
    assert isinstance(await provider.check(CTX, "ISSUE", accepted.tracking_code), ProviderTransient)    # no invoice


async def test_check_of_an_unknown_tracking_code_is_unknown_and_server_errors_keep_polling():
    fake = FakeSepay()
    provider, _ = make(fake)
    accepted = await provider.issue(CTX, sale_doc(), ref())

    assert isinstance(await provider.check(CTX, "ISSUE", "no-such-tracking"), ProviderUnknown)
    fake.check_script["*"] = deque([json_response(500, error_body("INTERNAL")), json_response(400, error_body("X"))])
    assert isinstance(await provider.check(CTX, "ISSUE", accepted.tracking_code), ProviderTransient)
    assert isinstance(await provider.check(CTX, "ISSUE", accepted.tracking_code), ProviderTransient)   # 4xx is not a verdict


# --- 409, lost answers, lookup (D-0002-06) ------------------------------------------------------------------------------

async def test_a_lost_answer_then_a_resend_never_creates_a_second_invoice():
    fake = FakeSepay()
    provider, _ = make(fake)
    reference = ref()
    fake.script.append("LOST")

    lost = await provider.issue(CTX, sale_doc(), reference)
    resent = await provider.issue(CTX, sale_doc(), reference)            # 409 -> lookup: still processing

    assert isinstance(lost, ProviderTransient)
    assert isinstance(resent, ProviderPending) and resent.tracking_code == "trk-0001"
    assert len(fake.documents) == 1
    fake.succeed(reference)
    ok = await provider.issue(CTX, sale_doc(), reference)                # 409 -> lookup: issued
    assert isinstance(ok, ProviderOk) and ok.provider_ref == reference and ok.total_amount == 49000
    assert len(fake.documents) == 1


async def test_409_with_a_failed_lookup_is_transient_not_failed():
    fake = FakeSepay()
    provider, _ = make(fake)
    reference = ref()
    await provider.issue(CTX, sale_doc(), reference)
    original = fake._route

    def broken(request, body):
        if request.method == "GET" and request.url.path == f"/v1/invoices/{reference}":
            return json_response(503, error_body("UNAVAILABLE"))
        return original(request, body)
    fake._route = broken

    assert isinstance(await provider.issue(CTX, sale_doc(), reference), ProviderTransient)


async def test_lookup_returns_none_when_absent_ok_when_issued_and_pending_otherwise():
    fake = FakeSepay()
    provider, _ = make(fake)
    reference = ref()

    assert await provider.lookup(CTX, reference) is None
    await provider.issue(CTX, sale_doc(), reference)
    assert isinstance(await provider.lookup(CTX, reference), ProviderPending)
    fake.succeed(reference)
    assert isinstance(await provider.lookup(CTX, reference), ProviderOk)


# --- error mapping (3.4) -----------------------------------------------------------------------------------------------

def fail_with(status: int, code: str, message: str = "lỗi"):
    return lambda: json_response(status, error_body(code, message))


@pytest.mark.parametrize("status, code", [
    (400, "VALIDATION_ERROR"), (400, "INVALID_IS_DRAFT_TYPE"), (400, "INVALID_ADJUSTMENT_TYPE"),
    (400, "REFERENCE_CODE_REQUIRED"), (400, "SELLER_STORE_NOT_FOUND"), (400, "SELLER_STORE_INACTIVE"),
    (422, "INVALID_ORIGIN_INVOICE"), (404, "ORIGIN_NOT_FOUND"),
])
async def test_document_errors_are_rejected_with_the_sepay_code(status, code):
    fake = FakeSepay()
    provider, _ = make(fake)
    fake.script.append(fail_with(status, code, "thông điệp"))

    result = await provider.issue(CTX, sale_doc(), ref())

    # INVALID_ORIGIN_INVOICE carries advice for the household instead of SePay's own wording (S10f)
    assert result == ProviderRejected(code, mapping.INVALID_ORIGIN_MESSAGE if code == "INVALID_ORIGIN_INVOICE" else "thông điệp")


@pytest.mark.parametrize("status, code, reason", [
    (500, "REGISTRATION_NOT_COMPLETE", "REGISTRATION_INCOMPLETE"),
    (500, "BILLING_IS_UNPAID", "BILLING_UNPAID"),
    (500, "QUOTA_HAS_BEEN_USERD_UP", "QUOTA_EXHAUSTED"),
    (500, "QUOTA_HAS_BEEN_USED_UP", "QUOTA_EXHAUSTED"),
    (422, "REGISTRATION_NOT_TAX_APPROVED", "NOT_TAX_APPROVED"),
    (422, "INVOICE_DATE_BEFORE_TAX_APPROVAL", "NOT_TAX_APPROVED"),
    (500, "EINVOICE_ACCOUNT_NOT_FOUND", "ACCOUNT_NOT_FOUND"),
    (404, "EINVOICE_ACCOUNT_NOT_FOUND", "ACCOUNT_NOT_FOUND"),
])
async def test_account_level_errors_block_the_account(status, code, reason):
    fake = FakeSepay()
    provider, _ = make(fake)
    fake.script.append(fail_with(status, code, "tài khoản"))

    assert await provider.issue(CTX, sale_doc(), ref()) == ProviderAccountBlocked(reason, "tài khoản")


@pytest.mark.parametrize("step", [
    fail_with(500, "INTERNAL"), fail_with(502, "BAD_GATEWAY"), fail_with(408, "TIMEOUT"), fail_with(403, "FORBIDDEN"),
    lambda: httpx.Response(200, text="<html>không phải JSON</html>"),
    lambda: json_response(200, {"success": True, "data": {}}),                      # no tracking_code
    lambda: json_response(200, {"success": True, "data": {"tracking_code": "bad code!"}}),
    httpx.ConnectError("refused"), httpx.ReadTimeout("slow"),
    lambda: httpx.Response(302, headers={"location": "https://evil.example/"}),
])
async def test_transient_failures_are_retried_never_rejected(step):
    fake = FakeSepay()
    provider, _ = make(fake)
    fake.script.append(step)

    result = await provider.issue(CTX, sale_doc(), ref())

    assert isinstance(result, ProviderTransient)
    assert {s.host for s in fake.seen} == {"einvoice-api-sandbox.sepay.vn"}         # redirects are not followed


@pytest.mark.parametrize("code", ["ISSUED_DATE_INVALID", "INVALID_ISSUED_DATE"])
async def test_a_refused_invoice_date_is_retried_once_then_rejected(code):
    fake = FakeSepay()
    provider, _ = make(fake)
    reference = ref()
    fake.script.extend([fail_with(400, code, "ngày"), fail_with(400, code, "ngày")])

    first = await provider.issue(CTX, sale_doc(), reference)
    second = await provider.issue(CTX, sale_doc(), reference)

    assert isinstance(first, ProviderTransient) and second == ProviderRejected(code, "ngày")


async def test_errors_caused_by_posTax_are_logged_at_error_level(caplog):
    fake = FakeSepay()
    provider, _ = make(fake)
    fake.script.append(fail_with(400, "INVALID_IS_DRAFT_TYPE"))
    reference = ref()

    with caplog.at_level(logging.ERROR):
        await provider.issue(CTX, sale_doc(), reference)

    assert any(r.levelno == logging.ERROR and "INVALID_IS_DRAFT_TYPE" in r.getMessage() for r in caplog.records)


async def test_unsupported_operations_unreadable_documents_and_incomplete_setup():
    fake = FakeSepay()
    provider, _ = make(fake)

    assert provider.capabilities.async_issue and provider.capabilities.replace and provider.capabilities.files
    assert not provider.capabilities.error_notice and not provider.capabilities.sync_registration
    assert (await provider.notify_error(CTX, ref(), sale_doc(), ref())).code == "EINVOICE_OPERATION_UNSUPPORTED"
    assert (await provider.register("0312345678", {})).code == "EINVOICE_OPERATION_UNSUPPORTED"
    legacy = await provider.issue(CTX, {"store_tax_code": "x", "lines": []}, ref())          # einvoice.v1 payload
    assert legacy.code == "PAYLOAD_SCHEMA_UNSUPPORTED"
    incomplete = await provider.issue(CTX._replace(invoice_series=None), sale_doc(), ref())
    assert isinstance(incomplete, ProviderTransient)
    assert fake.seen == [] or all(s.path == "/v1/token" for s in fake.seen)               # nothing was sent to SePay


async def test_replace_sends_the_new_document_with_the_replaced_reference():
    fake = FakeSepay()
    provider, _ = make(fake)
    original, reference = ref(), ref()

    result = await provider.replace(CTX, original, sale_doc(), reference)

    assert isinstance(result, ProviderAccepted)
    sent = next(s for s in fake.seen if s.path == "/v1/invoices/replace")
    assert sent.json["original_invoice_reference_code"] == original and sent.json["reference_code"] == reference


# --- token (D-0002-04) -------------------------------------------------------------------------------------------------

async def test_a_401_renews_the_token_once_and_resends_the_same_request():
    fake = FakeSepay()
    provider, _ = make(fake)
    await provider.issue(CTX, sale_doc(), ref())
    fake.expire_tokens()
    reference = ref()

    result = await provider.issue(CTX, sale_doc(), reference)

    assert isinstance(result, ProviderAccepted) and fake.token_calls == 2
    creates = [s for s in fake.seen if s.path == "/v1/invoices/create" and s.json["reference_code"] == reference]
    assert len(creates) == 2 and creates[0].authorization != creates[1].authorization     # resent with the new token


async def test_a_second_401_is_final_and_blocks_the_account():
    fake = FakeSepay()
    provider, _ = make(fake)
    fake.script.extend([lambda: json_response(401, error_body("TOKEN_EXPIRED")), lambda: json_response(401, error_body("TOKEN_EXPIRED"))])

    result = await provider.issue(CTX, sale_doc(), ref())

    assert isinstance(result, ProviderAccountBlocked) and result.reason == "INVALID_CREDENTIALS"
    assert fake.token_calls == 2                                                            # renewed once, not in a loop


async def test_wrong_credentials_block_the_account_without_sending_the_document():
    fake = FakeSepay()
    provider, _ = make(fake, loader=credentials(secret="wrong"))

    result = await provider.issue(CTX, sale_doc(), ref())

    assert isinstance(result, ProviderAccountBlocked) and result.reason == "INVALID_CREDENTIALS"
    assert fake.paths() == ["/v1/token"]


async def test_a_store_without_credentials_is_blocked_and_nothing_is_called():
    fake = FakeSepay()

    async def none(store_id):
        return None
    provider, _ = make(fake, loader=none)

    assert (await provider.issue(CTX, sale_doc(), ref())).reason == "INVALID_CREDENTIALS"
    assert fake.seen == []


async def test_token_endpoint_failures_are_transient_and_a_new_token_is_asked_next_time():
    fake = FakeSepay()
    provider, _ = make(fake)
    original = fake._route
    state = {"down": True}

    def flaky(request, body):
        if request.url.path == "/v1/token" and state["down"]:
            return json_response(503, error_body("DOWN"))
        return original(request, body)
    fake._route = flaky

    assert isinstance(await provider.issue(CTX, sale_doc(), ref()), ProviderTransient)
    state["down"] = False
    assert isinstance(await provider.issue(CTX, sale_doc(), ref()), ProviderAccepted)


async def test_two_requests_that_find_the_token_expired_renew_it_once():
    fake = FakeSepay(delay=0.01)
    provider, _ = make(fake)
    await provider.issue(CTX, sale_doc(), ref())
    fake.expire_tokens()

    results = await asyncio.gather(*(provider.issue(CTX, sale_doc(), ref()) for _ in range(2)))

    assert all(isinstance(r, ProviderAccepted) for r in results)
    assert fake.token_calls == 2                                                            # first + ONE renewal


async def test_token_manager_serializes_concurrent_renewals_with_the_stale_token():
    from app.modules.tax.einvoice.sepay.client import Issued, TokenManager

    clock, fetched = Clock(), []

    async def fetch(store_id):
        fetched.append(store_id)
        await asyncio.sleep(0.01)
        return Issued(f"token-{len(fetched)}", 86400)
    manager = TokenManager(fetch, clock)
    first = await manager.get(STORE)

    renewed = await asyncio.gather(*(manager.get(STORE, stale=first) for _ in range(5)))

    assert len(fetched) == 2 and set(renewed) == {"token-2"}


async def test_the_token_is_renewed_one_hour_before_it_expires_and_not_before():
    fake = FakeSepay(token_ttl=86400)
    provider, clock = make(fake)

    await provider.issue(CTX, sale_doc(), ref())
    clock.now += 86400 - 3600 - 60                                  # 23 h - 1 min since the token was issued
    await provider.issue(CTX, sale_doc(), ref())
    assert fake.token_calls == 1
    clock.now += 120                                                # inside the last hour
    await provider.issue(CTX, sale_doc(), ref())

    assert fake.token_calls == 2


async def test_forgetting_a_store_drops_its_token():
    fake = FakeSepay()
    provider, _ = make(fake)
    await provider.issue(CTX, sale_doc(), ref())

    provider.forget_store(STORE)
    await provider.issue(CTX, sale_doc(), ref())

    assert fake.token_calls == 2


# --- limits (D-0002-22) ------------------------------------------------------------------------------------------------

async def test_one_request_at_a_time_per_account_but_accounts_run_in_parallel():
    fake = FakeSepay(delay=0.01)
    provider, _ = make(fake)

    await asyncio.gather(*(provider.issue(CTX, sale_doc(), ref()) for _ in range(5)))
    assert fake.max_in_flight == 1

    other = CTX._replace(store_id=uuid.uuid4(), provider_account_id="acc-2")
    fake.max_in_flight = 0
    await asyncio.gather(provider.issue(CTX, sale_doc(), ref()), provider.issue(other, sale_doc(), ref()))
    assert fake.max_in_flight == 2


async def test_rate_limiter_allows_a_burst_then_five_per_second():
    clock = Clock()
    limiter = RateLimiter(5, clock, clock.sleep)
    stamps = []

    for _ in range(15):
        await limiter.acquire()
        stamps.append(clock.now)

    assert stamps[4] == stamps[0]                                   # the burst of 5 is immediate
    assert stamps[-1] - stamps[0] == pytest.approx(2.0, abs=0.01)   # 10 more at 5 per second
    assert all(b - a == pytest.approx(0.2, abs=0.01) for a, b in zip(stamps[4:], stamps[5:]))


async def test_the_client_waits_when_the_per_second_budget_is_used():
    fake = FakeSepay()
    provider, clock = make(fake, max_rps=2)

    for _ in range(6):
        await provider.issue(CTX, sale_doc(), ref())

    assert clock.sleeps and clock.now - 1000.0 >= 1.5               # 7 requests (6 + token) at 2 per second


async def test_429_with_retry_after_puts_the_account_on_cooldown_without_calling():
    fake = FakeSepay()
    provider, clock = make(fake)
    await provider.issue(CTX, sale_doc(), ref())
    fake.script.append(lambda: httpx.Response(429, headers={"Retry-After": "7"}, json=error_body("RATE_LIMITED")))

    limited = await provider.issue(CTX, sale_doc(), ref())
    calls = len(fake.seen)
    clock.now += 3
    cooling = await provider.issue(CTX, sale_doc(), ref())
    assert len(fake.seen) == calls                                  # nothing sent during the cooldown
    clock.now += 5
    after = await provider.issue(CTX, sale_doc(), ref())

    assert isinstance(limited, ProviderTransient) and "7" in limited.message
    assert isinstance(cooling, ProviderTransient)
    assert isinstance(after, ProviderAccepted)


async def test_429_without_retry_after_waits_thirty_seconds():
    fake = FakeSepay()
    provider, clock = make(fake)
    fake.script.append(lambda: httpx.Response(429, json=error_body("RATE_LIMITED")))

    assert isinstance(await provider.issue(CTX, sale_doc(), ref()), ProviderTransient)
    clock.now += 29
    assert isinstance(await provider.issue(CTX, sale_doc(), ref()), ProviderTransient)
    clock.now += 2
    assert isinstance(await provider.issue(CTX, sale_doc(), ref()), ProviderAccepted)


# --- secrets stay out of everything ----------------------------------------------------------------------------------

async def test_no_secret_or_token_reaches_logs_results_or_repr(caplog):
    fake = FakeSepay()
    provider, _ = make(fake)
    caplog.set_level(logging.DEBUG)
    results = []
    reference = ref()
    results.append(await provider.issue(CTX, sale_doc(), reference))
    fake.expire_tokens()                                             # 401 path
    results.append(await provider.issue(CTX, sale_doc(), ref()))
    fake.script.extend([fail_with(500, "BILLING_IS_UNPAID"), fail_with(400, "INVALID_IS_DRAFT_TYPE"), "LOST"])
    results.append(await provider.issue(CTX, sale_doc(), ref()))
    results.append(await provider.issue(CTX, sale_doc(), ref()))
    results.append(await provider.issue(CTX, sale_doc(), ref()))
    wrong, _ = make(fake, loader=credentials(secret="wrong-secret-value"))
    results.append(await wrong.issue(CTX._replace(store_id=uuid.uuid4()), sale_doc(), ref()))

    tokens = {s.authorization for s in fake.seen if s.authorization} | {f"tok-{n}" for n in range(1, 6)}
    visible = caplog.text + repr(results) + repr(provider) + repr(provider._client.tokens) + repr(credentials()) \
        + repr(await credentials()(STORE))
    assert CLIENT_SECRET not in visible and "wrong-secret-value" not in visible
    for token in tokens:
        assert token.removeprefix("Bearer ") not in visible
    assert "Basic " not in visible and "Bearer " not in visible


# --- read commands ---------------------------------------------------------------------------------------------------

async def test_read_commands():
    fake = FakeSepay(accounts=[{"id": "acc-1", "active": True, "tax_authority_approved_date": "2026-01-02",
                                "templates": [{"template_code": "2", "invoice_series": "C26TSE"}]}])
    provider, _ = make(fake)

    accounts = await provider.provider_accounts(CTX)
    one = await provider.provider_account(CTX, "acc-1")
    missing = await provider.provider_account(CTX, "nope")
    locations = await provider.business_locations(CTX)
    page = await provider.list_invoices(CTX, page=1, source="manual", document_type=1, seller_store_xid="x")
    usage = await provider.usage(CTX)

    assert accounts[0]["id"] == "acc-1" and one["templates"][0]["invoice_series"] == "C26TSE" and missing is None
    assert locations[0]["id"] == "loc-1" and usage == {"quota": 100, "used": 7}
    assert page.items[0]["source"] == "manual" and page.has_more is True
    listed = next(s for s in fake.seen if s.path == "/v1/invoices")
    assert listed.params == {"page": "1", "source": "manual", "document_type": "1", "seller_store_xid": "x"}
    last = await provider.list_invoices(CTX, page=2)
    assert last.has_more is False


async def test_read_commands_report_blocked_accounts_and_unreadable_answers():
    fake = FakeSepay()
    provider, _ = make(fake, loader=credentials(secret="wrong"))
    assert isinstance(await provider.provider_accounts(CTX), ProviderAccountBlocked)

    fake = FakeSepay()
    provider, _ = make(fake)
    original = fake._route
    fake._route = lambda request, body: (httpx.Response(200, text="oops") if request.url.path == "/v1/provider-accounts"
                                         else original(request, body))
    assert isinstance(await provider.provider_accounts(CTX), ProviderTransient)


async def test_download_decodes_base64_and_refuses_bad_or_huge_files():
    fake = FakeSepay()
    provider, _ = make(fake)
    fake.file_payload = {"content": base64.b64encode(b"%PDF-1.4 test").decode()}

    pdf = await provider.download(CTX, "trk-0001", "pdf")
    assert pdf.kind == "pdf" and pdf.content == b"%PDF-1.4 test" and pdf.content_type == "application/pdf"
    assert fake.seen[-1].params == {"type": "pdf"}

    fake.file_payload = {"content": "***not base64***"}
    assert isinstance(await provider.download(CTX, "trk-0001", "xml"), ProviderTransient)
    fake.file_payload = {"content": base64.b64encode(b"x" * (5 * 1024 * 1024 + 1)).decode()}
    assert isinstance(await provider.download(CTX, "trk-0001", "pdf"), ProviderTransient)
    fake.file_payload = {}
    assert isinstance(await provider.download(CTX, "trk-0001", "pdf"), ProviderTransient)
    assert isinstance(await provider.download(CTX, "trk-0001", "exe"), ProviderRejected)


async def test_a_response_larger_than_the_limit_is_not_read_into_memory():
    fake = FakeSepay()
    provider, _ = make(fake)
    fake.file_payload = {"content": "A" * 9_000_000}                  # above the 8 MB read cap

    assert isinstance(await provider.download(CTX, "trk-0001", "pdf"), ProviderTransient)


# --- invariants of the fake itself -------------------------------------------------------------------------------------

async def test_the_fake_keeps_one_document_per_reference_code():
    fake = FakeSepay()
    provider, _ = make(fake)
    reference = ref()

    for _ in range(3):
        await provider.issue(CTX, sale_doc(), reference)

    assert len(fake.documents) == 1 and copy.deepcopy(fake.documents[reference].body)["reference_code"] == reference

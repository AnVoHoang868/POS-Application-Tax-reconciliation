"""HttpEinvoiceProvider against the real mock app (in-process ASGI): mapping, Idempotency-Key, lost answers."""
import uuid
from datetime import datetime, timezone

import httpx
import pytest

from app.modules.tax.einvoice.http_provider import HttpEinvoiceProvider
from app.modules.tax.einvoice.provider import (
    ProviderOk, ProviderRejected, ProviderTransient, ProviderUnavailable, RegistrationOk,
)
from tests.tax.einvoice.einvoice_helpers import make_mock

CODE = "0312345678"
SELLER = {"name": "Hộ kinh doanh A", "address": "1 Lê Lợi", "tax_code": CODE}


def sale(total: int = 24_000, **extra) -> dict:
    return {"store_tax_code": CODE, "kind": "ORIGINAL", "pos_invoice_id": str(uuid.uuid4()), "pos_invoice_code": "HD1",
            "sold_at": "2026-11-16T03:00:00+00:00", "seller": SELLER, "buyer": None,
            "lines": [{"line_no": 1, "name": "Nước", "unit": "chai", "quantity": "2.000", "unit_price": total // 2,
                       "amount": total, "vat_reduced": False}],
            "total_amount": total, "vat_reduction_note": None, "late_reason": None, **extra}


async def _registered(mock):
    result = await mock.provider.register(CODE, {"name": "Hộ kinh doanh A", "address": "1 Lê Lợi"})
    assert isinstance(result, RegistrationOk) and result.registration_ref.startswith("MOCK-DK-")


async def test_register_issue_and_status_roundtrip(mock):
    await _registered(mock)

    ok = await mock.provider.issue(sale(), uuid.uuid4())

    assert isinstance(ok, ProviderOk) and ok.status == "ISSUED" and ok.provider_ref.startswith("MOCK-")
    assert ok.tax_authority_code.startswith("MOCK-") and ok.series.startswith("MOCK-") and ok.number == 1
    assert isinstance(ok.issued_at, datetime)
    assert await mock.provider.status(ok.provider_ref) == ok


async def test_registration_rejected_for_a_bad_tax_code(mock):
    result = await mock.provider.register("abc", {"name": "A", "address": "B"})

    assert isinstance(result, ProviderRejected) and result.code == "REGISTRATION_REJECTED"


async def test_unregistered_store_is_rejected_not_retryable(mock):
    result = await mock.provider.issue(sale(), uuid.uuid4())

    assert isinstance(result, ProviderRejected) and result.code == "STORE_NOT_REGISTERED"


async def test_invalid_content_is_rejected(mock):
    await _registered(mock)

    result = await mock.provider.issue(sale(total=1, lines=[]), uuid.uuid4())

    assert isinstance(result, ProviderRejected) and result.code == "INVALID_CONTENT"


async def test_same_key_twice_gives_the_same_invoice_and_the_mock_stores_one(mock):
    await _registered(mock)
    key, body = uuid.uuid4(), sale()

    first, second = await mock.provider.issue(body, key), await mock.provider.issue(body, key)

    assert first == second and len(await mock.invoices()) == 1


async def test_lost_answer_then_resend_with_the_same_key_does_not_duplicate(mock):
    await _registered(mock)
    key, body = uuid.uuid4(), sale()
    mock.transport.lose_next = 1  # the mock processes the call, the client never sees the answer

    lost = await mock.provider.issue(body, key)
    resent = await mock.provider.issue(body, key)

    assert isinstance(lost, ProviderTransient) and isinstance(resent, ProviderOk) and resent.status == "ISSUED"
    assert len(await mock.invoices()) == 1


async def test_same_key_with_other_content_is_rejected(mock):
    await _registered(mock)
    key = uuid.uuid4()
    await mock.provider.issue(sale(), key)

    result = await mock.provider.issue(sale(), key)  # different pos_invoice_id

    assert isinstance(result, ProviderRejected) and result.code == "IDEMPOTENCY_KEY_REUSED"


@pytest.mark.parametrize("profile", [{"error_rate": 1.0}, {"tax_system_down": True}])
async def test_5xx_and_tax_system_down_are_transient(mock, profile):
    await _registered(mock)
    await mock.faults(**profile)

    result = await mock.provider.issue(sale(), uuid.uuid4())

    assert isinstance(result, ProviderTransient) and result.message
    await mock.faults()  # recovered
    assert isinstance(await mock.provider.issue(sale(), uuid.uuid4()), ProviderOk)


async def test_wrong_api_key_is_transient_not_dead(tmp_path):
    mock = await make_mock(tmp_path)
    try:
        wrong = HttpEinvoiceProvider("http://mock", "sai-khoa", client=mock.http)

        result = await wrong.issue(sale(), uuid.uuid4())

        assert isinstance(result, ProviderTransient)
    finally:
        await mock.http.aclose()
        await mock.runtime.db.dispose()


async def test_adjust_replace_and_error_notice(mock):
    await _registered(mock)
    original = await mock.provider.issue(sale(), uuid.uuid4())
    adjustment = {"store_tax_code": CODE, "pos_invoice_id": "p", "reason": "Trả hàng", "total_amount": -4_000,
                  "sold_at": "2026-11-17T03:00:00+00:00"}

    adjusted = await mock.provider.adjust(original.provider_ref, adjustment, uuid.uuid4())
    too_much = await mock.provider.adjust(original.provider_ref, {**adjustment, "total_amount": -99_000}, uuid.uuid4())
    notice = await mock.provider.notify_error(original.provider_ref, {"store_tax_code": CODE, "reason": "Sai địa chỉ"},
                                              uuid.uuid4())
    replaced = await mock.provider.replace(original.provider_ref, sale(reason="Sai tên hàng"), uuid.uuid4())

    assert isinstance(adjusted, ProviderOk) and adjusted.status == "ISSUED" and adjusted.provider_ref != original.provider_ref
    assert isinstance(too_much, ProviderRejected) and too_much.code == "ADJUSTMENT_EXCEEDS_ORIGINAL"
    assert isinstance(notice, ProviderOk) and notice.provider_ref == original.provider_ref
    # the original became ADJUSTED, so it can no longer be replaced (only ISSUED originals can)
    assert isinstance(replaced, ProviderRejected) and replaced.code == "ORIGINAL_NOT_ISSUED"


async def test_end_of_day_mode_answers_received(mock):
    await _registered(mock)
    await mock.faults(issue_mode="END_OF_DAY")

    ok = await mock.provider.issue(sale(), uuid.uuid4())

    assert isinstance(ok, ProviderOk) and ok.status == "RECEIVED" and ok.tax_authority_code is None
    await mock.http.post("/v1/batches/close-day", headers={"X-Api-Key": "test-mock-key"})
    assert (await mock.provider.status(ok.provider_ref)).status == "ISSUED"


async def test_list_issued_filters_by_sale_time_and_includes_adjustments(mock):
    await _registered(mock)
    inside = await mock.provider.issue(sale(30_000), uuid.uuid4())
    await mock.provider.issue(sale(5_000, sold_at="2026-06-01T00:00:00+00:00"), uuid.uuid4())
    await mock.provider.adjust(inside.provider_ref, {
        "store_tax_code": CODE, "pos_invoice_id": "p", "reason": "Trả", "total_amount": -10_000,
        "sold_at": "2026-11-17T00:00:00+00:00"}, uuid.uuid4())

    docs = await mock.provider.list_issued(CODE, datetime(2026, 10, 1, tzinfo=timezone.utc),
                                           datetime(2026, 12, 31, tzinfo=timezone.utc))

    assert sorted(d["total_amount"] for d in docs) == [-10_000, 30_000]


async def test_list_failure_is_provider_unavailable(mock):
    await _registered(mock)
    wrong = HttpEinvoiceProvider("http://mock", "sai-khoa", client=mock.http)

    with pytest.raises(ProviderUnavailable):
        await wrong.list_issued(CODE, datetime(2026, 1, 1, tzinfo=timezone.utc), datetime(2026, 12, 31, tzinfo=timezone.utc))


@pytest.mark.parametrize("handler, expected", [
    (lambda r: httpx.Response(408), ProviderTransient),
    (lambda r: httpx.Response(429, json={"message": "chậm lại"}), ProviderTransient),
    (lambda r: httpx.Response(502), ProviderTransient),
    (lambda r: httpx.Response(400, json={"code": "X", "message": "sai"}), ProviderRejected),
    (lambda r: httpx.Response(422, text="not json"), ProviderRejected),
    (lambda r: httpx.Response(200, text="not json"), ProviderTransient),
    (lambda r: (_ for _ in ()).throw(httpx.ConnectError("down")), ProviderTransient),
    (lambda r: (_ for _ in ()).throw(httpx.ReadTimeout("slow")), ProviderTransient),
])
async def test_status_code_and_network_mapping(handler, expected):
    client = httpx.AsyncClient(transport=httpx.MockTransport(handler), base_url="http://x")
    provider = HttpEinvoiceProvider("http://x", "k", client=client)

    result = await provider.issue(sale(), uuid.uuid4())

    assert isinstance(result, expected)
    await client.aclose()


async def test_idempotency_key_and_api_key_headers_are_sent():
    seen = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen.update(request.headers)
        return httpx.Response(201, json={"provider_ref": "MOCK-1", "status": "RECEIVED"})

    client = httpx.AsyncClient(transport=httpx.MockTransport(handler), base_url="http://x")
    key = uuid.uuid4()

    result = await HttpEinvoiceProvider("http://x", "secret-key", client=client).issue(sale(), key)

    assert isinstance(result, ProviderOk) and result.status == "RECEIVED"
    assert seen["idempotency-key"] == str(key) and seen["x-api-key"] == "secret-key"
    await client.aclose()

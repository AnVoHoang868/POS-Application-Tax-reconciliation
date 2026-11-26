"""Spec 8A.4: content checks, registration, adjustment limits, MOCK- prefix, API key."""
import pytest

from tests.conftest import HEADERS, TAX_CODE, sale_body


def test_api_key_is_required_but_health_is_open(mock):
    assert mock.client.get("/v1/health").status_code == 200
    assert mock.client.get("/v1/invoices").status_code == 401
    assert mock.client.get("/v1/invoices", headers={"X-Api-Key": "sai"}).status_code == 401
    assert mock.client.get("/v1/invoices", headers=HEADERS).status_code == 200


def test_issue_returns_mock_prefixed_numbered_invoice(registered):
    res = registered.issue()
    body = res.json()

    assert res.status_code == 201 and body["status"] == "ISSUED" and body["label"] == "MÔ PHỎNG"
    assert body["provider_ref"].startswith("MOCK-") and body["tax_authority_code"].startswith("MOCK-")
    assert body["series"].startswith("MOCK-") and body["number"] == 1
    assert registered.issue().json()["number"] == 2  # increasing per series


@pytest.mark.parametrize("override, field", [
    ({"seller": {"name": "A", "address": "", "tax_code": TAX_CODE}}, "seller.address"),
    ({"seller": None}, "seller"),
    ({"lines": []}, "lines"),
    ({"lines": [{"line_no": 1, "name": "", "quantity": "1", "unit_price": 1, "amount": 1}], "total_amount": 1},
     "lines[1].name"),
    ({"lines": [{"line_no": 1, "name": "x", "quantity": "0", "unit_price": 1, "amount": 1}], "total_amount": 1},
     "lines[1].quantity"),
    ({"sold_at": None}, "sold_at"),
    ({"total_amount": 1}, "total_amount"),
    ({"pos_invoice_id": ""}, "pos_invoice_id"),
])
def test_missing_content_is_422(registered, override, field):
    res = registered.issue(**override)

    assert res.status_code == 422 and res.json()["code"] == "INVALID_CONTENT" and field in res.json()["fields"]


def test_unregistered_store_is_rejected_422(mock):
    res = mock.issue()

    assert res.status_code == 422 and res.json()["code"] == "STORE_NOT_REGISTERED"


def test_registration_rejected_for_bad_tax_code_then_invoices_rejected(mock):
    res = mock.post("/v1/registrations", {"store_tax_code": "abc", "name": "A", "address": "B"})

    assert res.status_code == 201 and res.json()["status"] == "REJECTED"
    assert mock.issue(store_tax_code="abc", seller={"name": "A", "address": "B", "tax_code": "abc"}).status_code == 422
    assert mock.get("/v1/registrations/abc").json()["status"] == "REJECTED"


def test_registration_twice_returns_existing(mock):
    mock.register()
    again = mock.post("/v1/registrations", {"store_tax_code": TAX_CODE, "name": "Khác", "address": "Khác"})

    assert again.status_code == 200 and again.json()["status"] == "ACCEPTED"


def _adjust(mock, ref, total, key="k-adj", **extra):
    body = {"store_tax_code": TAX_CODE, "pos_invoice_id": "p1", "reason": "Khách trả hàng",
            "sold_at": "2026-11-17T03:00:00Z", "total_amount": total, **extra}
    return mock.post(f"/v1/invoices/{ref}/adjust", body, key)


def test_adjustment_is_negative_references_original_and_marks_it_adjusted(registered):
    original = registered.issue().json()

    res = _adjust(registered, original["provider_ref"], -10000)

    assert res.status_code == 201 and res.json()["status"] == "ISSUED"
    full = registered.get(f"/v1/invoices/{res.json()['provider_ref']}").json()
    assert full["kind"] == "ADJUSTMENT" and full["total_amount"] == -10000
    assert full["reference_note"].startswith("Điều chỉnh cho hóa đơn")
    assert registered.get(f"/v1/invoices/{original['provider_ref']}").json()["status"] == "ADJUSTED"


@pytest.mark.parametrize("total, code", [(-24001, "ADJUSTMENT_EXCEEDS_ORIGINAL"), (5000, "INVALID_CONTENT"),
                                         (0, "INVALID_CONTENT")])
def test_bad_adjustment_is_422(registered, total, code):
    ref = registered.issue().json()["provider_ref"]

    res = _adjust(registered, ref, total)

    assert res.status_code == 422 and res.json()["code"] == code


def test_adjustments_together_cannot_exceed_original(registered):
    ref = registered.issue().json()["provider_ref"]
    assert _adjust(registered, ref, -20000, "a1").status_code == 201

    res = _adjust(registered, ref, -5000, "a2")

    assert res.status_code == 422 and res.json()["code"] == "ADJUSTMENT_EXCEEDS_ORIGINAL"
    assert res.json()["remaining_amount"] == 4000


def test_adjusting_an_unknown_invoice_is_404(registered):
    assert _adjust(registered, "MOCK-khong-co", -1).status_code == 404


def test_replace_marks_original_replaced_and_references_it(registered):
    original = registered.issue().json()

    res = registered.post(f"/v1/invoices/{original['provider_ref']}/replace",
                          sale_body(reason="Sai tên hàng"), "k-rep")

    assert res.status_code == 201
    assert registered.get(f"/v1/invoices/{original['provider_ref']}").json()["status"] == "REPLACED"
    assert registered.get(f"/v1/invoices/{res.json()['provider_ref']}").json()["reference_note"].startswith(
        "Thay thế cho hóa đơn")
    # a replaced invoice cannot be replaced again
    assert registered.post(f"/v1/invoices/{original['provider_ref']}/replace",
                           sale_body(reason="Lần 2"), "k-rep2").status_code == 422


def test_error_notice_is_recorded_without_reissuing(registered):
    ref = registered.issue().json()["provider_ref"]

    res = registered.post(f"/v1/invoices/{ref}/error-notice",
                          {"store_tax_code": TAX_CODE, "reason": "Sai địa chỉ người bán"}, "k-notice")

    assert res.status_code == 201 and res.json()["provider_ref"] == ref
    assert registered.get(f"/v1/invoices/{ref}").json()["notices"][0]["form"] == "04/SS-HĐĐT"


def test_list_filters_by_sale_time_status_and_store(registered):
    registered.issue(sold_at="2026-10-01T00:00:00Z")
    registered.issue(sold_at="2026-11-20T00:00:00Z")
    ref = registered.issue(sold_at="2026-11-21T00:00:00Z").json()["provider_ref"]
    _adjust(registered, ref, -1000, "k1")

    in_range = registered.get("/v1/invoices", store_tax_code=TAX_CODE, **{"from": "2026-11-01T00:00:00Z",
                                                                          "to": "2026-12-01T00:00:00Z"}).json()
    adjusted = registered.get("/v1/invoices", status="ADJUSTED").json()

    assert in_range["count"] == 3 and {i["kind"] for i in in_range["items"]} == {"ORIGINAL", "ADJUSTMENT"}
    assert adjusted["count"] == 1
    assert registered.get("/v1/invoices", store_tax_code="9999999999").json()["count"] == 0


def test_get_unknown_invoice_is_404(registered):
    assert registered.get("/v1/invoices/MOCK-khong-co").status_code == 404

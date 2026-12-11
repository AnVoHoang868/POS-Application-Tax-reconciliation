"""`einvoice.v2` neutral document (ADR-M11-0002 4.2-4.6) and the mock adapter. Pure unit tests, no database:
invariant with invoice-level discounts, payment-method code, merged lines for a third quantity decimal, late-issue note,
and the conversion of v2 to the mock body v1."""
import uuid
from datetime import datetime, timezone
from decimal import Decimal

import pytest

from app.modules.tax.collector.einvoice_source import DocLine, ReturnDoc, SaleDoc, Seller
from app.modules.tax.einvoice.documents import (
    PayloadInvariantError, build_adjustment_document, build_sale_document, check_invariant, has_extra_quantity_digit,
    late_issue_note, payment_method_code,
)
from app.modules.tax.einvoice.mock_adapter import MockEinvoiceAdapter, to_mock_body
from app.modules.tax.einvoice.provider import ProviderContext, ProviderOk

SELLER = Seller(name="Hộ kinh doanh Test", address="1 Lê Lợi, Hà Nội", tax_code="0312345678")
SOLD = datetime(2026, 11, 20, 3, 0, tzinfo=timezone.utc)
CTX = ProviderContext(store_id=uuid.uuid4(), provider_code="MOCK", registered_tax_code="0312345678")


def _line(no=1, *, quantity="3", unit_price=100_000, amount=270_000, share=30_000, unit="lon", name="Nước"):
    return DocLine(line_no=no, name=name, unit=unit, quantity=Decimal(quantity), unit_price=unit_price, amount=amount,
                   vat_reduced=False, item_code=f"SKU{no}", discount_amount=share)


def _sale(lines, *, total, voucher=0, manual=0, loyalty=0, payment=None):
    paid = total - voucher - manual - loyalty if payment is None else payment
    return SaleDoc(invoice_id=uuid.uuid4(), invoice_code="HD000123", completed_at=SOLD, payment_amount=paid,
                   lines=tuple(lines), total_amount=total, voucher_discount=voucher, manual_discount=manual,
                   loyalty_discount=loyalty)


# ---------------------------------------------------------------------------------------------- invariant

def test_voucher_lines_before_discount_discounts_apart_and_total_is_the_payment():
    doc = _sale([_line()], total=300_000, voucher=30_000)

    payload = build_sale_document(doc, SELLER, ("CASH",), False)

    line = payload["lines"][0]
    assert payload["schema"] == "einvoice.v2" and payload["kind"] == "ORIGINAL" and payload["buyer"] is None
    assert (line["gross_amount"], line["discount_amount"], line["amount"], line["invoice_discount_share"]) == (
        300_000, 0, 300_000, 30_000)
    assert payload["invoice_discounts"] == [{"type": "VOUCHER", "amount": 30_000}]
    assert payload["total_amount"] == doc.payment_amount == 270_000
    assert (sum(ln["amount"] for ln in payload["lines"]) - sum(d["amount"] for d in payload["invoice_discounts"])
            == payload["total_amount"])


def test_every_kind_of_invoice_discount_is_listed_and_the_invariant_still_holds():
    lines = [_line(1, quantity="2", unit_price=50_000, amount=90_000, share=10_000),
             _line(2, quantity="1", unit_price=200_000, amount=170_000, share=30_000)]
    doc = _sale(lines, total=300_000, voucher=10_000, manual=25_000, loyalty=5_000)

    payload = build_sale_document(doc, SELLER, ("CASH", "VIETQR"), False)

    assert [(d["type"], d["amount"]) for d in payload["invoice_discounts"]] == [
        ("VOUCHER", 10_000), ("MANUAL", 25_000), ("LOYALTY", 5_000)]
    assert payload["total_amount"] == 260_000 and payload["payment_methods"] == ["CASH", "VIETQR"]
    assert payload["payment_method"] == "TM/CK"


def test_a_sale_without_discount_has_no_invoice_discounts():
    payload = build_sale_document(_sale([_line(share=0, amount=300_000)], total=300_000), SELLER, ("CASH",), False)

    assert payload["invoice_discounts"] == [] and payload["total_amount"] == 300_000


def test_a_sale_that_does_not_add_up_is_refused_not_queued():
    doc = _sale([_line()], total=300_000, voucher=30_000, payment=269_000)

    with pytest.raises(PayloadInvariantError) as error:
        build_sale_document(doc, SELLER, ("CASH",), False)

    assert error.value.code == "EINVOICE_PAYLOAD_INVALID" and "HD000123" in error.value.message


def test_check_invariant_accepts_adjustments_with_negative_lines():
    check_invariant({"lines": [{"amount": -40_000}, {"amount": -10_000}], "total_amount": -50_000})
    with pytest.raises(PayloadInvariantError):
        check_invariant({"lines": [{"amount": -40_000}], "total_amount": -50_000})


# ---------------------------------------------------------------------------------------------- payment method

@pytest.mark.parametrize("methods, code", [
    (["CASH"], "TM"),
    (["VIETQR"], "CK"),
    (["BANK_TRANSFER"], "CK"),
    (["VIETQR", "BANK_TRANSFER"], "CK"),
    (["CASH", "VIETQR"], "TM/CK"),
    (["BANK_TRANSFER", "CASH"], "TM/CK"),
    (["CARD"], "KHAC"),
    (["E_WALLET"], "KHAC"),
    (["CASH", "CARD"], "KHAC"),
    (["VIETQR", "E_WALLET"], "KHAC"),
    ([], "KHAC"),
])
def test_payment_method_code(methods, code):
    assert payment_method_code(methods) == code


# ---------------------------------------------------------------------------------------------- O-04 merge

@pytest.mark.parametrize("quantity, extra", [("1.235", True), ("0.005", True), ("2.500", False), ("3.000", False),
                                              ("0.010", False), ("12.340", False)])
def test_third_decimal_digit_detection(quantity, extra):
    assert has_extra_quantity_digit(Decimal(quantity)) is extra


def test_quantity_with_a_third_decimal_is_merged_into_one_line_with_the_exact_value():
    weighed = _line(1, quantity="1.235", unit_price=40_000, amount=49_400, share=0, unit="kg", name="Táo")
    counted = _line(2, quantity="2.500", unit_price=10_000, amount=25_000, share=0, unit="kg", name="Nho")
    payload = build_sale_document(_sale([weighed, counted], total=74_400), SELLER, ("CASH",), False)

    merged, kept = payload["lines"]

    assert (merged["quantity"], merged["unit_price"], merged["amount"], merged["gross_amount"]) == (
        "1.000", 49_400, 49_400, 49_400)
    assert merged["name"] == "Táo (1,235 kg)"
    assert (kept["quantity"], kept["unit_price"], kept["name"]) == ("2.500", 10_000, "Nho")
    assert payload["total_amount"] == 74_400


def test_merged_line_unit_price_is_the_value_before_the_invoice_discount():
    line = _line(1, quantity="1.235", unit_price=40_000, amount=44_460, share=4_940, unit="kg", name="Táo")

    payload = build_sale_document(_sale([line], total=49_400, voucher=4_940), SELLER, ("CASH",), False)

    assert payload["lines"][0]["unit_price"] == payload["lines"][0]["gross_amount"] == 49_400
    assert payload["total_amount"] == 44_460


def test_merged_name_without_a_unit_has_no_dangling_space():
    line = _line(1, quantity="1.235", unit_price=1_000, amount=1_235, share=0, unit="", name="Dây")

    assert build_sale_document(_sale([line], total=1_235), SELLER, ("CASH",), False)["lines"][0]["name"] == "Dây (1,235)"


# ---------------------------------------------------------------------------------------------- adjustment

def test_adjustment_document_is_negative_and_totals_its_lines():
    ret = ReturnDoc(return_order_id=uuid.uuid4(), return_code="TH0001", invoice_id=uuid.uuid4(),
                    invoice_code="HD000123", return_time=SOLD, total_refund_amount=99_999,
                    lines=(_line(1, quantity="1", unit_price=100_000, amount=-90_000, share=0),
                           _line(2, quantity="1.235", unit_price=10_000, amount=-12_350, share=0, unit="kg")))

    payload = build_adjustment_document(ret, SELLER)

    assert payload["kind"] == "ADJUSTMENT" and payload["schema"] == "einvoice.v2" and payload["invoice_discounts"] == []
    assert payload["total_amount"] == -102_350 != -ret.total_refund_amount     # the lines decide, not the refund total
    assert payload["lines"][1]["quantity"] == "1.000" and payload["lines"][1]["unit_price"] == 12_350
    assert payload["pos_return_code"] == "TH0001" and payload["reason"]


# ---------------------------------------------------------------------------------------------- late invoice note

def test_late_note_names_the_sale_day_when_the_send_day_differs():
    sold = datetime(2026, 11, 20, 16, 59, tzinfo=timezone.utc)                   # 23:59 on 20/11 in Vietnam
    sent = datetime(2026, 11, 20, 17, 1, tzinfo=timezone.utc)                    # 00:01 on 21/11 in Vietnam

    assert late_issue_note(sold, sent, "HD000123") == "Lập cho giao dịch ngày 20/11/2026 (HD000123)"


def test_no_late_note_on_the_same_vietnam_day():
    sold = datetime(2026, 11, 20, 1, 0, tzinfo=timezone.utc)
    sent = datetime(2026, 11, 20, 16, 59, tzinfo=timezone.utc)                   # still 20/11 in Vietnam

    assert late_issue_note(sold, sent, "HD000123") is None


# ---------------------------------------------------------------------------------------------- mock adapter

def test_mock_body_has_lines_after_the_invoice_discounts_that_add_up_to_the_total():
    lines = [_line(1, quantity="2", unit_price=50_000, amount=90_000, share=10_000),
             _line(2, quantity="1", unit_price=200_000, amount=180_000, share=20_000)]
    payload = build_sale_document(_sale(lines, total=300_000, voucher=30_000), SELLER, ("CASH",), False)

    body = to_mock_body(CTX, payload)

    assert [line["amount"] for line in body["lines"]] == [90_000, 180_000]
    assert sum(line["amount"] for line in body["lines"]) == body["total_amount"] == 270_000
    assert body["store_tax_code"] == body["seller"]["tax_code"] == "0312345678"
    assert set(body["lines"][0]) == {"line_no", "name", "unit", "quantity", "unit_price", "amount", "vat_reduced"}
    assert {"schema", "invoice_discounts", "payment_methods"}.isdisjoint(body)


def test_mock_body_of_an_adjustment_keeps_the_negative_amounts():
    ret = ReturnDoc(return_order_id=uuid.uuid4(), return_code="TH0001", invoice_id=uuid.uuid4(),
                    invoice_code="HD000123", return_time=SOLD, total_refund_amount=50_000,
                    lines=(_line(1, quantity="1", unit_price=50_000, amount=-50_000, share=0),))

    body = to_mock_body(CTX, build_adjustment_document(ret, SELLER))

    assert body["total_amount"] == -50_000 and body["lines"][0]["amount"] == -50_000
    assert body["pos_return_id"] == str(ret.return_order_id) and body["reason"] and "buyer" not in body


def test_a_document_that_is_not_v2_passes_through_unchanged():
    legacy = {"store_tax_code": "0312345678", "kind": "ORIGINAL", "lines": [], "total_amount": 0}

    assert to_mock_body(CTX, legacy) is legacy


class _RecordingClient:
    def __init__(self):
        self.calls = []

    async def aclose(self):
        return None

    async def issue(self, payload, key):
        self.calls.append(("issue", payload, key))
        return ProviderOk("ISSUED", "MOCK-1", "MK26", 1, "MOCK-CODE")

    async def status(self, provider_ref):
        self.calls.append(("status", provider_ref))
        return ProviderOk("ISSUED", provider_ref, "MK26", 1, "MOCK-CODE")


async def test_adapter_turns_the_reference_code_into_the_idempotency_key_and_declares_sync_capabilities():
    client = _RecordingClient()
    adapter = MockEinvoiceAdapter(client)
    reference = uuid.uuid4()
    payload = build_sale_document(_sale([_line()], total=300_000, voucher=30_000), SELLER, ("CASH",), False)

    result = await adapter.issue(CTX, payload, str(reference))

    assert isinstance(result, ProviderOk) and client.calls[0][2] == reference
    assert client.calls[0][1]["total_amount"] == 270_000
    caps = adapter.capabilities
    assert (caps.async_issue, caps.error_notice, caps.replace, caps.sync_registration, caps.files) == (
        False, True, True, True, False)
    assert await adapter.lookup(CTX, str(reference)) is None                       # a resend is safe with the mock
    assert (await adapter.check(CTX, "ISSUE", "MOCK-1")).provider_ref == "MOCK-1"


async def test_adapter_refuses_a_reference_code_that_is_not_a_uuid():
    adapter = MockEinvoiceAdapter(_RecordingClient())

    result = await adapter.issue(CTX, {}, "not-a-uuid")

    assert result.code == "INVALID_REFERENCE_CODE"


def test_buyer_of_the_sale_goes_into_the_document():
    import dataclasses
    buyer = {"type": "company", "name": "CÔNG TY TNHH THỬ NGHIỆM", "tax_code": "0102030405"}
    doc = dataclasses.replace(_sale([_line()], total=300_000), buyer=buyer)

    assert build_sale_document(doc, SELLER, ("CASH",), False)["buyer"] == buyer

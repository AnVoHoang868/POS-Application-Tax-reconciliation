"""Builds the PROVIDER-NEUTRAL document `einvoice.v2` of a sale or a return (ADR-M11-0002 4.2, spec 8A.4).

Used both when the scanner queues a document and when a FAILED document is retried (payload rebuilt from current data,
so a corrected seller address is picked up). The outbox stores this neutral document; everything that depends on the
moment of sending or on the provider account (invoice date, account, template, series, reference code) is added by the
provider adapter at send time (D-0002-09). The seller tax code is always the one the provider ACCEPTED at registration
(`einvoice_provider_configs.registered_tax_code`), never the free-text `stores.tax_code`: a store admin can edit the
latter, so it must not decide whose invoices these are.

Invariant of an ORIGINAL document (checked before it is queued, `PayloadInvariantError` otherwise):
    sum(lines.amount) - sum(invoice_discounts.amount) = total_amount = invoices.payment_amount
`lines.amount` is the line value BEFORE the invoice-level discounts (voucher, manual, loyalty); the POS spreads those
discounts over the lines (BR-POS-04) and stores the spread in `invoice_details.discount_amount`, which is only kept here
as the informational `invoice_discount_share`. A line has no discount of its own in the POS (`discount_amount` = 0).
"""
from __future__ import annotations

import dataclasses
import uuid
from dataclasses import dataclass
from datetime import datetime
from decimal import Decimal
from typing import Any, Iterable, Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import EinvoiceKind, EinvoiceRegistrationStatus, OutboxOperation, PaymentMethod
from app.db.models.einvoice import EinvoiceOutbox, EinvoiceProviderConfig, InvoiceEinvoice
from app.modules.tax.collector import einvoice_source as source
from app.modules.tax.einvoice.codes import EinvoiceError
from app.modules.tax.engine.codes import ReductionCode
from app.modules.tax.rules.repository import find_active_rule_set, to_rule_set_in
from app.services.ledger import vn_date

SCHEMA = "einvoice.v2"
# ND174 Dieu 1.3.b note. [XÁC MINH] exact wording to be confirmed by the accountant before real use.
VAT_REDUCTION_NOTE = ("Đã giảm 20% mức tỷ lệ % để tính thuế GTGT theo Nghị quyết 204/2025/QH15 "
                      "và Nghị định 174/2025/NĐ-CP")
RETURN_REASON = "Hàng bán bị trả lại"
_TWO_DECIMALS = Decimal("0.01")


class PayloadInvariantError(AppError):
    """The line sum, the invoice-level discounts and the payment of a sale do not add up: nothing is queued."""

    """tạo lỗi khi nội dung hóa đơn không khớp số liệu"""
    def __init__(self, message: str):
        super().__init__("EINVOICE_PAYLOAD_INVALID", message, 500)


@dataclass(frozen=True, slots=True)
class Prepared:
    payload: dict[str, Any]
    amount_total: int
    vat_reduction_noted: bool


# --- pure helpers (no DB, no clock) ---------------------------------------------------------------------------

"""đổi cách thanh toán sang mã trên hóa đơn: TM, CK, TM/CK, KHAC"""
def payment_method_code(methods: Iterable[str]) -> str:
    """Invoice payment-method code of the CONFIRMED methods (ADR 4.6): CASH only -> TM; VIETQR and/or BANK_TRANSFER
    -> CK; CASH with VIETQR/BANK_TRANSFER -> TM/CK; anything else (CARD, E_WALLET, no confirmed payment) -> KHAC.
    [XÁC MINH] KHAC for card and e-wallet (a card payment may be written as CK)."""
    chosen = set(methods)
    bank = {PaymentMethod.VIETQR.value, PaymentMethod.BANK_TRANSFER.value}
    cash = PaymentMethod.CASH.value
    if not chosen or chosen - bank - {cash}:
        return "KHAC"
    if chosen == {cash}:
        return "TM"
    return "CK" if cash not in chosen else "TM/CK"


"""kiểm tra số lượng có chữ số thập phân thứ ba (SePay chỉ nhận 2 chữ số)"""
def has_extra_quantity_digit(quantity: Decimal) -> bool:
    """True when the quantity has a non-zero third decimal digit (SePay accepts two decimals only)."""
    return quantity != quantity.quantize(_TWO_DECIMALS)


"""viết số lượng kiểu Việt Nam (dấu phẩy) để ghi vào tên hàng"""
def _vietnamese_quantity(quantity: Decimal) -> str:
    return f"{quantity:.3f}".replace(".", ",")


"""đổi một dòng hàng của đơn bán thành một dòng hóa đơn"""
def _line(line: source.DocLine, *, gross: int, share: int) -> dict[str, Any]:
    """One `einvoice.v2` line. A quantity with a third decimal digit is merged (O-04, D-0002-11): quantity 1, unit price
    = the line value, the real quantity moves into the name, so the value stays exact to the dong."""
    name, unit_price, quantity = line.name, line.unit_price, f"{line.quantity:.3f}"
    if has_extra_quantity_digit(line.quantity):
        name = f"{line.name} ({_vietnamese_quantity(line.quantity)} {line.unit})".replace(" )", ")")
        unit_price, quantity = abs(gross), "1.000"
    return {"line_no": line.line_no, "line_type": "GOODS", "item_code": line.item_code, "name": name,
            "unit": line.unit, "quantity": quantity, "unit_price": unit_price, "gross_amount": gross,
            "discount_amount": 0, "amount": gross, "invoice_discount_share": share, "vat_reduced": line.vat_reduced}


"""lấy thông tin người bán (tên, địa chỉ, mã số thuế)"""
def _seller(seller: source.Seller) -> dict[str, str]:
    return {"name": seller.name, "address": seller.address, "tax_code": seller.tax_code}


"""liệt kê các khoản giảm giá cả đơn (voucher, giảm tay, điểm)"""
def _invoice_discounts(doc: source.SaleDoc) -> list[dict[str, Any]]:
    kinds = (("VOUCHER", doc.voucher_discount), ("MANUAL", doc.manual_discount), ("LOYALTY", doc.loyalty_discount))
    return [{"type": kind, "amount": amount} for kind, amount in kinds if amount]


"""kiểm tra tổng dòng trừ chiết khấu phải bằng tổng tiền"""
def check_invariant(payload: dict[str, Any]) -> None:
    """sum(lines.amount) - sum(invoice_discounts.amount) = total_amount (raises `PayloadInvariantError`)."""
    lines = sum(line["amount"] for line in payload["lines"])
    discounts = sum(d["amount"] for d in payload.get("invoice_discounts", ()))
    if lines - discounts != payload["total_amount"]:
        raise PayloadInvariantError(
            f"Hóa đơn {payload.get('pos_invoice_code')}: tổng dòng ({lines}) trừ chiết khấu hóa đơn ({discounts}) "
            f"khác tổng tiền ({payload['total_amount']})")


"""dựng nội dung hóa đơn bán hàng"""
def build_sale_document(
    doc: source.SaleDoc, seller: source.Seller, payment_methods: tuple[str, ...], vat_reduction_noted: bool,
    kind: EinvoiceKind = EinvoiceKind.ORIGINAL,
) -> dict[str, Any]:
    lines = [_line(line, gross=line.amount + line.discount_amount, share=line.discount_amount) for line in doc.lines]
    payload = {
        "schema": SCHEMA, "kind": kind.value, "pos_invoice_id": str(doc.invoice_id),
        "pos_invoice_code": doc.invoice_code, "sold_at": doc.completed_at.isoformat(), "seller": _seller(seller),
        "buyer": doc.buyer, "lines": lines, "invoice_discounts": _invoice_discounts(doc),
        "total_amount": doc.payment_amount,
        "payment_methods": list(payment_methods), "payment_method": payment_method_code(payment_methods),
        "vat_reduction_note": VAT_REDUCTION_NOTE if vat_reduction_noted else None, "late_reason": None,
    }
    check_invariant(payload)
    return payload


"""dựng nội dung hóa đơn điều chỉnh giảm khi khách trả hàng"""
def build_adjustment_document(doc: source.ReturnDoc, seller: source.Seller) -> dict[str, Any]:
    """Adjustment total = minus the sum of the return lines (spec 16 point 12), so it always equals the line sum.
    `total_refund_amount` is not used: it can differ from the lines (refund rounding, fees). Line amounts are negative."""
    lines = [_line(line, gross=line.amount, share=0) for line in doc.lines]
    payload = {
        "schema": SCHEMA, "kind": EinvoiceKind.ADJUSTMENT.value, "pos_invoice_id": str(doc.invoice_id),
        "pos_invoice_code": doc.invoice_code, "pos_return_id": str(doc.return_order_id),
        "pos_return_code": doc.return_code, "sold_at": doc.return_time.isoformat(), "seller": _seller(seller),
        "buyer": None, "lines": lines, "invoice_discounts": [], "total_amount": sum(line["amount"] for line in lines),
        "reason": RETURN_REASON,
    }
    check_invariant(payload)
    return payload


"""ghi chú khi hóa đơn lập khác ngày với ngày bán"""
def late_issue_note(sold_at: datetime, sent_at: datetime, pos_invoice_code: str) -> Optional[str]:
    """Note for an invoice issued on another (Vietnam) calendar day than the sale (SePay dates the invoice with the
    day it is sent, D-0002-12). None when both fall on the same day. Computed at send time: the neutral document
    cannot know the sending day."""
    sold_day = vn_date(sold_at)
    if vn_date(sent_at) == sold_day:
        return None
    return f"Lập cho giao dịch ngày {sold_day.strftime('%d/%m/%Y')} ({pos_invoice_code})"


# --- database side -----------------------------------------------------------------------------------------------

"""lấy mã số thuế đã đăng ký, chưa đăng ký thì báo lỗi"""
async def registered_tax_code(db: AsyncSession, store_id: uuid.UUID) -> str:
    """Tax code the provider accepted for the store. 422 EINVOICE_NOT_REGISTERED when there is none."""
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if (cfg is None or cfg.registration_status != EinvoiceRegistrationStatus.ACCEPTED or not cfg.registered_tax_code):
        raise AppError(EinvoiceError.EINVOICE_NOT_REGISTERED, "Cửa hàng chưa đăng ký hóa đơn điện tử", 422)
    return cfg.registered_tax_code


"""lấy người bán kèm mã số thuế đã đăng ký"""
async def registered_seller(db: AsyncSession, store_id: uuid.UUID) -> source.Seller:
    """Seller block of every payload: name and address from the store, tax code from the registration."""
    seller = await source.load_seller(db, store_id)
    return dataclasses.replace(seller, tax_code=await registered_tax_code(db, store_id))


"""kiểm tra hóa đơn có phải ghi chú giảm thuế GTGT không"""
async def vat_reduction_noted(db: AsyncSession, store_id: uuid.UUID, doc: source.SaleDoc) -> bool:
    """True when ALL hold (ADR 9.2): the profile of the sale year enables the reduction, the sale date (VN) lies inside
    the VAT_REDUCTION_20 validity, and at least one line is eligible."""
    if not any(line.vat_reduced for line in doc.lines):
        return False
    day = vn_date(doc.completed_at)
    if not await source.vat_reduction_enabled(db, store_id, day.year):
        return False
    rule_set = await find_active_rule_set(db, day)
    program = to_rule_set_in(rule_set).reductions.get(ReductionCode.VAT_REDUCTION_20) if rule_set else None
    return program is not None and program.valid_from <= day <= program.valid_to


"""đọc đơn bán và dựng hóa đơn gốc"""
async def prepare_sale(db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID) -> Prepared:
    doc = await source.load_sale(db, store_id, invoice_id)
    seller = await registered_seller(db, store_id)
    noted = await vat_reduction_noted(db, store_id, doc)
    methods = await source.load_payment_methods(db, store_id, invoice_id)
    return Prepared(build_sale_document(doc, seller, methods, noted), doc.payment_amount, noted)


"""dựng hóa đơn thay thế từ đơn bán, dùng thông tin người mua đã sửa"""
async def prepare_replacement(
    db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID, buyer: Optional[dict[str, Any]],
) -> Prepared:
    """Full new content of a sale for a REPLACEMENT e-invoice: current POS data, with the buyer block replaced when
    the household corrected it (e.g. the customer asks afterwards for the company name and tax code)."""
    doc = await source.load_sale(db, store_id, invoice_id)
    if buyer is not None:
        doc = dataclasses.replace(doc, buyer=buyer)
    seller = await registered_seller(db, store_id)
    noted = await vat_reduction_noted(db, store_id, doc)
    methods = await source.load_payment_methods(db, store_id, invoice_id)
    return Prepared(build_sale_document(doc, seller, methods, noted, EinvoiceKind.REPLACEMENT), doc.payment_amount, noted)


"""dựng hóa đơn điều chỉnh thông tin người mua (số tiền 0)"""
async def prepare_info_adjustment(
    db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID, buyer: dict[str, Any], note: str,
) -> Prepared:
    """Document of a buyer-information adjustment: no goods lines, total 0, the corrected buyer and one printed line
    saying what changed. The provider uses `buyer` as sent, so the caller passes the whole corrected block."""
    doc = await source.load_sale(db, store_id, invoice_id)
    seller = await registered_seller(db, store_id)
    payload = {
        "schema": SCHEMA, "kind": EinvoiceKind.INFO_ADJUSTMENT.value, "adjustment_type": "info",
        "pos_invoice_id": str(doc.invoice_id), "pos_invoice_code": doc.invoice_code, "sold_at": doc.completed_at.isoformat(),
        "seller": _seller(seller), "buyer": buyer, "lines": [], "invoice_discounts": [], "total_amount": 0,
        "info_text": note,
    }
    check_invariant(payload)
    return Prepared(payload, 0, False)


"""đọc phiếu trả hàng và dựng hóa đơn điều chỉnh"""
async def prepare_adjustment(db: AsyncSession, store_id: uuid.UUID, return_order_id: uuid.UUID) -> Prepared:
    doc = await source.load_return(db, store_id, return_order_id)
    seller = await registered_seller(db, store_id)
    payload = build_adjustment_document(doc, seller)
    return Prepared(payload, payload["total_amount"], False)


"""dựng lại nội dung của một hóa đơn đã có để gửi lại"""
async def prepare_for(db: AsyncSession, einvoice: InvoiceEinvoice) -> tuple[str, Prepared]:
    """(outbox operation, payload) of an existing e-invoice row. ORIGINAL and ADJUSTMENT are rebuilt from current data;
    a REPLACEMENT or INFO_ADJUSTMENT keeps the document built when it was requested (it carries the buyer the household typed)."""
    if einvoice.kind == EinvoiceKind.ORIGINAL:
        return OutboxOperation.ISSUE.value, await prepare_sale(db, einvoice.store_id, einvoice.invoice_id)
    if einvoice.kind == EinvoiceKind.ADJUSTMENT:
        return OutboxOperation.ADJUST.value, await prepare_adjustment(db, einvoice.store_id, einvoice.return_order_id)
    last = (await db.execute(select(EinvoiceOutbox.payload).where(EinvoiceOutbox.einvoice_id == einvoice.id)
                             .order_by(EinvoiceOutbox.created_at.desc(), EinvoiceOutbox.id.desc()).limit(1))).scalar_one_or_none()
    if last is None:
        raise AppError(EinvoiceError.EINVOICE_RETRY_NOT_ALLOWED, "Không có nội dung hóa đơn thay thế để gửi lại", 409)
    operation = OutboxOperation.ADJUST if einvoice.kind == EinvoiceKind.INFO_ADJUSTMENT else OutboxOperation.REPLACE
    return operation.value, Prepared(last, int(einvoice.amount_total), einvoice.vat_reduction_noted)

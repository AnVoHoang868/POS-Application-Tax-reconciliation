"""Sources of the e-invoice slice (ADR-M11-0001 2.2, 9.2): sales and returns to issue, document content, missing invoices.

SELECT only, every query filters by `store_id`. Does not import the POS or returns modules and makes no HTTP call.
This module is not added to `collector/__init__.py` (it would touch a file of another slice): import it directly.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import datetime
from decimal import Decimal
from typing import Optional

from sqlalchemy import and_, exists, func, select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import aliased

from app.core.errors import not_found
from app.db.enum import EinvoiceKind, EinvoiceStatus, InvoiceStatus, PaymentStatus, ReturnStatus
from app.db.models.einvoice import InvoiceEinvoice
from app.db.models.invoice import Invoice, InvoiceDetail, InvoicePayment
from app.db.models.product import Product
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.db.models.store import Store
from app.db.models.tax import TaxProfile
from app.modules.tax.collector.window import REVENUE_LINE_TYPES


@dataclass(frozen=True, slots=True)
class DocLine:
    line_no: int
    name: str
    unit: str
    quantity: Decimal
    unit_price: int
    amount: int
    vat_reduced: bool
    item_code: str = ""
    discount_amount: int = 0   # share of the invoice-level discounts allocated to this line (POS I-10)


@dataclass(frozen=True, slots=True)
class SaleDoc:
    invoice_id: uuid.UUID
    invoice_code: str
    completed_at: datetime
    payment_amount: int
    lines: tuple[DocLine, ...]
    total_amount: int = 0              # before invoice-level discounts
    voucher_discount: int = 0
    manual_discount: int = 0
    loyalty_discount: int = 0
    buyer: Optional[dict] = None        # SePay-style buyer block; None = retail sale ("Khách lẻ")


@dataclass(frozen=True, slots=True)
class ReturnDoc:
    return_order_id: uuid.UUID
    return_code: str
    invoice_id: uuid.UUID
    invoice_code: str
    return_time: datetime
    total_refund_amount: int
    lines: tuple[DocLine, ...]


@dataclass(frozen=True, slots=True)
class Seller:
    name: str
    address: str
    tax_code: str


@dataclass(frozen=True, slots=True)
class MissingSale:
    invoice_id: uuid.UUID
    invoice_code: str
    completed_at: datetime
    payment_amount: int


"""đọc tên và địa chỉ người bán"""
async def load_seller(db: AsyncSession, store_id: uuid.UUID) -> Seller:
    row = (await db.execute(select(Store.name, Store.address, Store.tax_code).where(Store.id == store_id))).one_or_none()
    if row is None:
        raise not_found()
    return Seller(name=row.name or "", address=row.address or "", tax_code=row.tax_code or "")


"""điều kiện: đơn đã có hóa đơn gốc"""
def _original_exists(store_id: uuid.UUID, invoice_id, *, issued_only: bool = False):
    cond = [InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.invoice_id == invoice_id,
            InvoiceEinvoice.kind == EinvoiceKind.ORIGINAL.value]
    if issued_only:
        cond.append(InvoiceEinvoice.status == EinvoiceStatus.ISSUED.value)
    return exists().where(and_(*cond))


"""tìm đơn hoàn thành chưa có hóa đơn"""
async def find_sale_ids_to_issue(
    db: AsyncSession, store_id: uuid.UUID, registered_at: datetime, limit: int,
) -> list[uuid.UUID]:
    """COMPLETED invoices completed at or after registration that have no ORIGINAL e-invoice yet (oldest first)."""
    stmt = (select(Invoice.id)
            .where(Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
                   Invoice.completed_at >= registered_at, ~_original_exists(store_id, Invoice.id))
            .order_by(Invoice.completed_at, Invoice.id).limit(limit))
    return list((await db.scalars(stmt)).all())


"""tính tổng tiền hàng của một phiếu trả"""
def _return_amount():
    """Sum of the revenue lines of a return (what `prepare_adjustment` writes, sign aside). A return of 0 VND has nothing
    to adjust: the provider refuses a non-negative adjustment, so it would sit in FAILED forever. It is skipped here
    and in the reconciliation, so it is never reported as missing either."""
    return (select(func.coalesce(func.sum(ReturnOrderDetail.amount), 0))
            .where(ReturnOrderDetail.return_order_id == ReturnOrder.id,
                   ReturnOrderDetail.line_type.in_(REVENUE_LINE_TYPES)).scalar_subquery())


"""tìm phiếu trả hàng cần lập hóa đơn điều chỉnh"""
async def find_returns_to_adjust(
    db: AsyncSession, store_id: uuid.UUID, registered_at: datetime, limit: int, provider_code: Optional[str] = None,
) -> list[tuple[uuid.UUID, uuid.UUID]]:
    """(return_order_id, original_einvoice_id) of COMPLETED returns whose invoice has an ORIGINAL e-invoice and
    that have no ADJUSTMENT yet. Returns of invoices sold before registration are never adjusted (no original).
    Returns of an invoice that has a PENDING or ISSUED REPLACEMENT are left out too: the replaced original is cancelled
    and SePay does not adjust a replacement, so such a return would stay queued for ever. It shows up in the
    reconciliation as `ADJUSTMENT_NOT_ISSUED` for a person to settle.
    With `provider_code`, only originals issued through that provider count: an adjustment must go to the provider that
    holds the original (an original of the mock is unknown to SePay; ADR-M11-0002 S10f)."""
    adj = aliased(InvoiceEinvoice)
    adjusted = exists().where(and_(adj.store_id == store_id, adj.return_order_id == ReturnOrder.id,
                                   adj.kind == EinvoiceKind.ADJUSTMENT.value))
    original = InvoiceEinvoice
    rep = aliased(InvoiceEinvoice)
    replaced = exists().where(and_(
        rep.store_id == store_id, rep.invoice_id == ReturnOrder.invoice_id, rep.kind == EinvoiceKind.REPLACEMENT.value,
        rep.status.in_((EinvoiceStatus.PENDING.value, EinvoiceStatus.ISSUED.value))))
    stmt = (select(ReturnOrder.id, original.id)
            .join(original, and_(original.invoice_id == ReturnOrder.invoice_id, original.store_id == store_id,
                                 original.kind == EinvoiceKind.ORIGINAL.value))
            .where(ReturnOrder.store_id == store_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
                   ReturnOrder.return_time >= registered_at, ~adjusted, ~replaced, _return_amount() > 0)
            .order_by(ReturnOrder.return_time, ReturnOrder.id).limit(limit))
    if provider_code is not None:
        stmt = stmt.where(original.provider_code == provider_code)
    return [(r, o) for r, o in (await db.execute(stmt)).all()]


"""đọc đơn bán và các dòng hàng"""
async def load_sale(db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID) -> SaleDoc:
    inv = (await db.execute(select(Invoice).where(Invoice.id == invoice_id, Invoice.store_id == store_id))).scalar_one_or_none()
    if inv is None:
        raise not_found()
    rows = (await db.execute(
        select(InvoiceDetail, Product.name, Product.unit, Product.sku)
        .join(Product, Product.id == InvoiceDetail.product_id)
        .where(InvoiceDetail.invoice_id == invoice_id, InvoiceDetail.line_type.in_(REVENUE_LINE_TYPES))
        .order_by(InvoiceDetail.line_no))).all()
    lines = tuple(DocLine(line_no=i, name=name, unit=unit or "", quantity=d.quantity, unit_price=d.selling_price,
                          amount=d.amount, vat_reduced=d.vat_reduction_eligible, item_code=sku or "",
                          discount_amount=d.discount_amount)
                  for i, (d, name, unit, sku) in enumerate(rows, start=1))
    return SaleDoc(invoice_id=inv.id, invoice_code=inv.invoice_code, completed_at=inv.completed_at,
                   payment_amount=inv.payment_amount, lines=lines, total_amount=inv.total_amount,
                   voucher_discount=inv.voucher_discount_amount, manual_discount=inv.manual_discount_amount,
                   loyalty_discount=inv.loyalty_discount_amount, buyer=_buyer_block(inv))


"""lấy thông tin người mua từ đơn"""
def _buyer_block(inv: Invoice) -> Optional[dict]:
    """Buyer of the e-invoice from the sale columns. Empty keys are omitted (sandbox accepts type+name)."""
    if inv.buyer_name is None:
        return None
    block = {"type": inv.buyer_type or "company", "name": inv.buyer_name, "tax_code": inv.buyer_tax_code,
             "address": inv.buyer_address, "email": inv.buyer_email}
    return {k: v for k, v in block.items() if v}


"""lấy các cách thanh toán đã xác nhận"""
async def load_payment_methods(db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID) -> tuple[str, ...]:
    """Distinct methods of the CONFIRMED payments of an invoice (sorted). Empty for a sale without a confirmed payment."""
    rows = await db.scalars(select(InvoicePayment.payment_method).where(
        InvoicePayment.store_id == store_id, InvoicePayment.invoice_id == invoice_id,
        InvoicePayment.status == PaymentStatus.CONFIRMED.value).distinct())
    return tuple(sorted(rows.all()))


"""đọc phiếu trả hàng"""
async def load_return(db: AsyncSession, store_id: uuid.UUID, return_order_id: uuid.UUID) -> ReturnDoc:
    row = (await db.execute(
        select(ReturnOrder, Invoice.invoice_code).join(Invoice, Invoice.id == ReturnOrder.invoice_id)
        .where(ReturnOrder.id == return_order_id, ReturnOrder.store_id == store_id))).one_or_none()
    if row is None:
        raise not_found()
    ret, invoice_code = row
    details = (await db.execute(
        select(ReturnOrderDetail, Product.name, Product.unit, Product.sku)
        .join(Product, Product.id == ReturnOrderDetail.product_id)
        .where(ReturnOrderDetail.return_order_id == return_order_id,
               ReturnOrderDetail.line_type.in_(REVENUE_LINE_TYPES))
        .order_by(ReturnOrderDetail.line_no))).all()
    lines = tuple(DocLine(line_no=i, name=name, unit=unit or "", quantity=d.quantity, unit_price=d.refund_price,
                          amount=-d.amount, vat_reduced=False, item_code=sku or "")
                  for i, (d, name, unit, sku) in enumerate(details, start=1))
    return ReturnDoc(return_order_id=ret.id, return_code=ret.return_code, invoice_id=ret.invoice_id,
                     invoice_code=invoice_code, return_time=ret.return_time,
                     total_refund_amount=ret.total_refund_amount, lines=lines)


"""kiểm tra hộ có bật giảm thuế GTGT trong năm"""
async def vat_reduction_enabled(db: AsyncSession, store_id: uuid.UUID, year: int) -> bool:
    return bool(await db.scalar(select(TaxProfile.vat_reduction_enabled)
                                .where(TaxProfile.store_id == store_id, TaxProfile.tax_year == year)))


"""tìm đơn chưa phát hành hóa đơn trong kỳ"""
async def find_missing_sales(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime, limit: int,
) -> list[MissingSale]:
    """COMPLETED invoices in [start, end) without an ISSUED ORIGINAL e-invoice (any other state, or none at all)."""
    stmt = (select(Invoice.id, Invoice.invoice_code, Invoice.completed_at, Invoice.payment_amount)
            .where(Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
                   Invoice.completed_at >= start, Invoice.completed_at < end,
                   ~_original_exists(store_id, Invoice.id, issued_only=True))
            .order_by(Invoice.completed_at, Invoice.id).limit(limit))
    return [MissingSale(*row) for row in (await db.execute(stmt)).all()]


"""đếm đơn chưa phát hành hóa đơn trong kỳ"""
async def count_missing_sales(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> int:
    """Number of COMPLETED invoices in [start, end) without an ISSUED ORIGINAL e-invoice (same filter as the list above)."""
    stmt = (select(func.count(Invoice.id))
            .where(Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
                   Invoice.completed_at >= start, Invoice.completed_at < end,
                   ~_original_exists(store_id, Invoice.id, issued_only=True)))
    return int(await db.scalar(stmt) or 0)


@dataclass(frozen=True, slots=True)
class UnadjustedReturn:
    return_order_id: uuid.UUID
    return_code: str
    invoice_id: uuid.UUID
    return_time: datetime
    amount: int  # sum of the revenue lines (same figure the adjustment e-invoice carries)


"""tìm phiếu trả chưa có hóa đơn điều chỉnh"""
async def find_unadjusted_returns(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime, limit: int,
) -> list[UnadjustedReturn]:
    """COMPLETED returns in [start, end) without an ISSUED ADJUSTMENT e-invoice."""
    issued = exists().where(and_(
        InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.return_order_id == ReturnOrder.id,
        InvoiceEinvoice.kind == EinvoiceKind.ADJUSTMENT.value,
        InvoiceEinvoice.status == EinvoiceStatus.ISSUED.value))
    stmt = (select(ReturnOrder.id, ReturnOrder.return_code, ReturnOrder.invoice_id, ReturnOrder.return_time,
                   _return_amount().label("amount"))
            .where(ReturnOrder.store_id == store_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
                   ReturnOrder.return_time >= start, ReturnOrder.return_time < end, ~issued,
                   _return_amount() > 0)
            .order_by(ReturnOrder.return_time, ReturnOrder.id).limit(limit))
    return [UnadjustedReturn(*row) for row in (await db.execute(stmt)).all()]


"""lấy mã đơn để hiển thị"""
async def invoice_codes(db: AsyncSession, store_id: uuid.UUID, invoice_ids: list[uuid.UUID]) -> dict[uuid.UUID, str]:
    """`invoice_code` of the given invoices (for e-invoice listings)."""
    if not invoice_ids:
        return {}
    rows = await db.execute(select(Invoice.id, Invoice.invoice_code).where(
        Invoice.store_id == store_id, Invoice.id.in_(set(invoice_ids))))
    return {i: c for i, c in rows.all()}

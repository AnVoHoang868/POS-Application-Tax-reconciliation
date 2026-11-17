"""Builds the provider request body of a sale or a return (contract `POST /v1/invoices`, ADR 9.6, spec 8A.4).

Used both when the scanner queues a document and when a FAILED document is retried (payload rebuilt from current data,
so a corrected seller address is picked up). The seller tax code is always the one the provider ACCEPTED at
registration (`einvoice_provider_configs.registered_tax_code`), never the free-text `stores.tax_code`: a store admin
can edit the latter, so it must not decide whose invoices these are.
"""
from __future__ import annotations

import dataclasses
import uuid
from dataclasses import dataclass
from typing import Any

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import EinvoiceKind, EinvoiceRegistrationStatus, OutboxOperation
from app.db.models.einvoice import EinvoiceProviderConfig, InvoiceEinvoice
from app.modules.tax.collector import einvoice_source as source
from app.modules.tax.einvoice.codes import EinvoiceError
from app.modules.tax.engine.codes import ReductionCode
from app.modules.tax.rules.repository import find_active_rule_set, to_rule_set_in
from app.services.ledger import vn_date

# ND174 Dieu 1.3.b note. [XÁC MINH] exact wording to be confirmed by the accountant before real use.
VAT_REDUCTION_NOTE = ("Đã giảm 20% mức tỷ lệ % để tính thuế GTGT theo Nghị quyết 204/2025/QH15 "
                      "và Nghị định 174/2025/NĐ-CP")
RETURN_REASON = "Hàng bán bị trả lại"


@dataclass(frozen=True, slots=True)
class Prepared:
    payload: dict[str, Any]
    amount_total: int
    vat_reduction_noted: bool


def _line(line: source.DocLine) -> dict[str, Any]:
    return {"line_no": line.line_no, "name": line.name, "unit": line.unit, "quantity": f"{line.quantity:.3f}",
            "unit_price": line.unit_price, "amount": line.amount, "vat_reduced": line.vat_reduced}


def _seller(seller: source.Seller) -> dict[str, str]:
    return {"name": seller.name, "address": seller.address, "tax_code": seller.tax_code}


async def registered_tax_code(db: AsyncSession, store_id: uuid.UUID) -> str:
    """Tax code the provider accepted for the store. 422 EINVOICE_NOT_REGISTERED when there is none."""
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if (cfg is None or cfg.registration_status != EinvoiceRegistrationStatus.ACCEPTED or not cfg.registered_tax_code):
        raise AppError(EinvoiceError.EINVOICE_NOT_REGISTERED, "Cửa hàng chưa đăng ký hóa đơn điện tử", 422)
    return cfg.registered_tax_code


async def registered_seller(db: AsyncSession, store_id: uuid.UUID) -> source.Seller:
    """Seller block of every payload: name and address from the store, tax code from the registration."""
    seller = await source.load_seller(db, store_id)
    return dataclasses.replace(seller, tax_code=await registered_tax_code(db, store_id))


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


async def prepare_sale(db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID) -> Prepared:
    doc = await source.load_sale(db, store_id, invoice_id)
    seller = await registered_seller(db, store_id)
    noted = await vat_reduction_noted(db, store_id, doc)
    payload = {
        "store_tax_code": seller.tax_code, "kind": EinvoiceKind.ORIGINAL.value, "pos_invoice_id": str(doc.invoice_id),
        "pos_invoice_code": doc.invoice_code, "sold_at": doc.completed_at.isoformat(), "seller": _seller(seller),
        "buyer": None, "lines": [_line(line) for line in doc.lines], "total_amount": doc.payment_amount,
        "vat_reduction_note": VAT_REDUCTION_NOTE if noted else None, "late_reason": None,
    }
    return Prepared(payload, doc.payment_amount, noted)


async def prepare_adjustment(db: AsyncSession, store_id: uuid.UUID, return_order_id: uuid.UUID) -> Prepared:
    """Adjustment total = minus the sum of the return lines (spec 16 point 12), so it always equals the line sum.
    `total_refund_amount` is not used: it can differ from the lines (refund rounding, fees)."""
    doc = await source.load_return(db, store_id, return_order_id)
    seller = await registered_seller(db, store_id)
    total = sum(line.amount for line in doc.lines)  # line amounts are already negative
    payload = {
        "store_tax_code": seller.tax_code, "kind": EinvoiceKind.ADJUSTMENT.value, "pos_invoice_id": str(doc.invoice_id),
        "pos_invoice_code": doc.invoice_code, "pos_return_id": str(doc.return_order_id),
        "pos_return_code": doc.return_code, "sold_at": doc.return_time.isoformat(), "seller": _seller(seller),
        "lines": [_line(line) for line in doc.lines], "total_amount": total, "reason": RETURN_REASON,
    }
    return Prepared(payload, total, False)


async def prepare_for(db: AsyncSession, einvoice: InvoiceEinvoice) -> tuple[str, Prepared]:
    """(outbox operation, rebuilt payload) of an existing e-invoice row. REPLACEMENT has no automatic producer yet."""
    if einvoice.kind == EinvoiceKind.ORIGINAL:
        return OutboxOperation.ISSUE.value, await prepare_sale(db, einvoice.store_id, einvoice.invoice_id)
    if einvoice.kind == EinvoiceKind.ADJUSTMENT:
        return OutboxOperation.ADJUST.value, await prepare_adjustment(db, einvoice.store_id, einvoice.return_order_id)
    raise AppError(EinvoiceError.EINVOICE_RETRY_NOT_ALLOWED, "Hóa đơn thay thế chưa hỗ trợ gửi lại tự động", 409)

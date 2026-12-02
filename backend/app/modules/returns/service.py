"""Nghiệp vụ trả hàng M8: tra cứu hóa đơn, lập phiếu, duyệt / từ chối, danh sách.

Quy tắc đáng chú ý:
- Hóa đơn có voucher phải trả hết một lần (`RETURN_FULL_REQUIRED`): không cho trả một phần.
- Hóa đơn còn phiếu `PENDING_APPROVAL` thì chưa lập thêm phiếu trả (`RETURN_PENDING_APPROVAL`).
- Trả combo: nguyên dòng cha, các dòng con đi theo tỷ lệ; không trả riêng dòng con.
"""
from __future__ import annotations

import hashlib
import json
import uuid
from datetime import date
from decimal import Decimal
from typing import Optional

from sqlalchemy import func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.modules.notifications.service import notify
from app.core.errors import AppError, is_unique_violation, not_found
from app.db.enum import InvoiceLineType, InvoiceStatus, ReturnStatus
from app.db.models.account import Account
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.modules.pos import lifecycle, repository
from app.modules.pos.actor import Actor
from app.modules.pos.pricing import QUANTITY_SCALE
from app.modules.returns import apply as apply_ops
from app.modules.returns.schemas import (
    CreateReturnRequest, LookupInvoiceResponse, LookupLineResponse, ReturnLineInput,
)
from app.services.audit import audit
from app.services.ledger import next_document_code, round_vnd, utcnow
from app.services.subscription import ensure_writable

ZERO = Decimal("0.000")


def compute_request_hash(payload: CreateReturnRequest) -> str:
    canonical = json.dumps(payload.model_dump(mode="json"), sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def _validation(field: str, message: str) -> AppError:
    return AppError("VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ", 400,
                    {"fields": [{"field": field, "message": message}]})


def _returnable(detail: InvoiceDetail) -> Decimal:
    return detail.quantity - detail.returned_quantity


async def load_return(
    db: AsyncSession, store_id: uuid.UUID, return_id: uuid.UUID, *, for_update: bool = False
) -> Optional[ReturnOrder]:
    stmt = (
        select(ReturnOrder)
        .options(
            selectinload(ReturnOrder.items).selectinload(ReturnOrderDetail.product),
            selectinload(ReturnOrder.creator), selectinload(ReturnOrder.invoice), selectinload(ReturnOrder.account),
        )
        .where(ReturnOrder.id == return_id, ReturnOrder.store_id == store_id)
        .execution_options(populate_existing=True)
    )
    if for_update:
        stmt = stmt.with_for_update(of=ReturnOrder)
    return (await db.execute(stmt)).scalar_one_or_none()


async def _has_pending(db: AsyncSession, invoice_id: uuid.UUID) -> bool:
    return (await db.execute(
        select(ReturnOrder.id).where(ReturnOrder.invoice_id == invoice_id,
                                     ReturnOrder.status == ReturnStatus.PENDING_APPROVAL.value).limit(1)
    )).first() is not None


async def _refunded_by_detail(db: AsyncSession, invoice_id: uuid.UUID) -> dict[uuid.UUID, int]:
    """Tiền đã hoàn theo từng dòng hóa đơn gốc (chỉ phiếu đã hoàn tất)."""
    rows = (await db.execute(
        select(ReturnOrderDetail.invoice_detail_id, func.coalesce(func.sum(ReturnOrderDetail.amount), 0))
        .join(ReturnOrder, ReturnOrder.id == ReturnOrderDetail.return_order_id)
        .where(ReturnOrder.invoice_id == invoice_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
               ReturnOrderDetail.line_type != InvoiceLineType.COMBO_PARENT.value)
        .group_by(ReturnOrderDetail.invoice_detail_id)
    )).all()
    return {r[0]: int(r[1]) for r in rows}


def _line_refund(detail: InvoiceDetail, quantity: Decimal, already_refunded: int) -> int:
    """
    Tiền hoàn = thành tiền dòng sau giảm × (đã trả + trả lần này) ÷ số lượng, trừ số đã hoàn (M8-R2).
    Tính lũy kế nên nhiều lần trả không lệch làm tròn; không vượt thành tiền của dòng.
    """
    target = round_vnd(Decimal(detail.amount) * (detail.returned_quantity + quantity) / detail.quantity)
    return max(0, min(target - already_refunded, detail.amount - already_refunded))


def _plan_lines(
    invoice: Invoice, lines: list[ReturnLineInput], refunded: dict[uuid.UUID, int],
) -> list[ReturnOrderDetail]:
    """Chuyển các dòng yêu cầu thành dòng phiếu (chưa gắn phiếu): mở combo, kiểm số lượng và serial."""
    by_id = {d.id: d for d in invoice.details}
    children: dict[uuid.UUID, list[InvoiceDetail]] = {}
    for d in invoice.details:
        if d.parent_detail_id is not None:
            children.setdefault(d.parent_detail_id, []).append(d)

    planned: list[ReturnOrderDetail] = []
    for idx, line in enumerate(lines):
        detail = by_id.get(line.invoice_detail_id)
        if detail is None:
            raise _validation(f"lines.{idx}.invoice_detail_id", "Dòng không thuộc hóa đơn này.")
        if detail.line_type == InvoiceLineType.COMBO_CHILD.value:
            raise AppError("RETURN_COMBO_PARTIAL_NOT_SUPPORTED",
                           "Combo chỉ được trả nguyên gói, không trả riêng từng thành phần.", 422,
                           {"invoice_detail_id": str(detail.id)})
        if line.quantity > _returnable(detail):
            raise AppError("RETURN_QUANTITY_EXCEEDED", "Số lượng trả vượt quá số lượng còn trả được.", 422,
                           {"invoice_detail_id": str(detail.id), "returnable": f"{_returnable(detail):.3f}"})
        if (detail.serial_number or None) != line.serial:
            raise AppError("RETURN_SERIAL_MISMATCH", "Serial/IMEI không khớp với dòng hàng đã bán.", 422,
                           {"invoice_detail_id": str(detail.id)})

        if detail.line_type == InvoiceLineType.NORMAL.value:
            amount = _line_refund(detail, line.quantity, refunded.get(detail.id, 0))
            planned.append(_make_item(detail, line, line.quantity, amount, InvoiceLineType.NORMAL.value))
            continue

        # Combo: dòng cha chỉ để hiển thị; dòng con mang tiền và kho theo tỷ lệ
        whole = line.quantity == _returnable(detail)
        child_items: list[ReturnOrderDetail] = []
        for child in sorted(children.get(detail.id, []), key=lambda c: c.line_no):
            if whole:
                child_qty = _returnable(child)
            else:
                child_qty = (child.quantity * line.quantity / detail.quantity).quantize(QUANTITY_SCALE)
            if child_qty <= 0:
                continue
            if child_qty > _returnable(child):
                raise AppError("RETURN_QUANTITY_EXCEEDED", "Số lượng trả vượt quá số lượng còn trả được.", 422,
                               {"invoice_detail_id": str(child.id)})
            amount = _line_refund(child, child_qty, refunded.get(child.id, 0))
            child_items.append(_make_item(child, line, child_qty, amount, InvoiceLineType.COMBO_CHILD.value))
        parent = _make_item(detail, line, line.quantity, sum(c.amount for c in child_items),
                            InvoiceLineType.COMBO_PARENT.value)
        planned.append(parent)
        planned.extend(child_items)

    for no, item in enumerate(planned, start=1):
        item.line_no = no
    return planned


def _make_item(detail: InvoiceDetail, line: ReturnLineInput, quantity: Decimal, amount: int,
               line_type: str) -> ReturnOrderDetail:
    return ReturnOrderDetail(
        id=uuid.uuid4(), line_type=line_type, invoice_detail_id=detail.id, product_id=detail.product_id,
        batch_id=detail.batch_id, quantity=quantity, refund_price=round_vnd(Decimal(amount) / quantity),
        amount=amount, unit_cost=detail.cost_price, restock=line.restock, serial_number=detail.serial_number,
        reason=line.reason,
    )


def _enforce_full_return(invoice: Invoice, planned: list[ReturnOrderDetail]) -> None:
    """Hóa đơn có voucher phải trả hết: mọi dòng cấp trên trả đủ số lượng đã bán, trong một phiếu."""
    returned_full = {i.invoice_detail_id for i in planned
                     if i.line_type != InvoiceLineType.COMBO_CHILD.value}
    planned_qty = {i.invoice_detail_id: i.quantity for i in planned}
    missing = [
        str(d.id) for d in apply_ops.top_level_details(invoice)
        if d.id not in returned_full or planned_qty[d.id] != d.quantity or d.returned_quantity != 0
    ]
    if missing:
        raise AppError(
            "RETURN_FULL_REQUIRED",
            "Hóa đơn có áp dụng voucher phải trả hết toàn bộ hàng trong một lần, không trả một phần.", 422,
            {"reason": "VOUCHER_USED", "invoice_detail_ids": missing},
        )


class ReturnService:
    # ------------------------------------------------------------------ tra cứu
    @staticmethod
    async def lookup(db: AsyncSession, actor: Actor, q: str, limit: int) -> list[LookupInvoiceResponse]:
        rows, _ = await repository.list_invoices(
            db, actor.store_id, created_by=None, status=InvoiceStatus.COMPLETED.value, customer_id=None,
            from_date=None, to_date=None, q=q, limit=limit, offset=0)
        result: list[LookupInvoiceResponse] = []
        for row in rows:
            invoice = await repository.load_invoice(db, actor.store_id, row.id)
            if invoice is None:
                continue
            top = apply_ops.top_level_details(invoice)
            if all(d.returned_quantity >= d.quantity for d in top):
                continue  # đã trả hết
            lines = []
            for d in invoice.details:
                is_child = d.line_type == InvoiceLineType.COMBO_CHILD.value
                lines.append(LookupLineResponse(
                    invoice_detail_id=d.id, line_type=d.line_type, parent_id=d.parent_detail_id,
                    product_id=d.product_id, product_name=d.product.name, sku=d.product.sku or "",
                    batch_id=d.batch_id, quantity=d.quantity, returned_quantity=d.returned_quantity,
                    returnable_quantity=ZERO if is_child else _returnable(d), amount=d.amount,
                    serial=d.serial_number,
                ))
            result.append(LookupInvoiceResponse(
                invoice_id=invoice.id, invoice_code=invoice.invoice_code, return_status=invoice.return_status,
                customer_id=invoice.customer_id, customer_name=getattr(invoice.customer, "name", None),
                payment_amount=invoice.payment_amount, completed_at=invoice.completed_at,
                full_return_required=invoice.voucher_id is not None,
                has_pending_return=await _has_pending(db, invoice.id), lines=lines,
            ))
        return result

    # ------------------------------------------------------------------ lập phiếu
    @staticmethod
    async def create(db: AsyncSession, actor: Actor, payload: CreateReturnRequest) -> tuple[ReturnOrder, bool]:
        """Trả về (phiếu, created); created = False khi là request gửi lại cùng nội dung."""
        request_hash = compute_request_hash(payload)
        if not await ReturnService._find_replay(db, actor.store_id, payload.id, request_hash):
            try:
                if await ReturnService._create(db, actor, payload, request_hash):
                    return await ReturnService._load(db, actor.store_id, payload.id), True
            except IntegrityError as exc:
                await db.rollback()
                if not is_unique_violation(exc):
                    raise
                if not await ReturnService._find_replay(db, actor.store_id, payload.id, request_hash):
                    raise AppError("STATE_CONFLICT",
                                   "Dữ liệu vừa được thay đổi bởi thao tác khác, vui lòng gửi lại phiếu trả.", 409)
        return await ReturnService._load(db, actor.store_id, payload.id), False

    @staticmethod
    async def _load(db: AsyncSession, store_id: uuid.UUID, return_id: uuid.UUID) -> ReturnOrder:
        order = await load_return(db, store_id, return_id)
        if order is None:
            raise not_found("Không tìm thấy phiếu trả hàng.")
        return order

    @staticmethod
    async def _find_replay(db: AsyncSession, store_id: uuid.UUID, return_id: uuid.UUID, request_hash: str) -> bool:
        row = (await db.execute(
            select(ReturnOrder.store_id, ReturnOrder.request_hash).where(ReturnOrder.id == return_id)
        )).first()
        if row is None:
            return False
        if row.store_id != store_id or row.request_hash != request_hash:
            raise AppError("DUPLICATE_REQUEST", "Mã phiếu trả này đã được dùng với nội dung khác.", 409,
                           {"id": str(return_id)})
        return True

    @staticmethod
    async def _create(db: AsyncSession, actor: Actor, payload: CreateReturnRequest, request_hash: str) -> bool:
        """Ghi phiếu và commit. False: phiếu cùng id đã được request trước đó ghi xong (gửi lại)."""
        store_id = actor.store_id
        await ensure_writable(db, store_id)
        now = utcnow()

        invoice = await repository.load_invoice(db, store_id, payload.invoice_id, for_update=True)
        if invoice is None:
            raise not_found("Không tìm thấy hóa đơn.")
        if await ReturnService._find_replay(db, store_id, payload.id, request_hash):
            await db.rollback()
            return False
        if invoice.status != InvoiceStatus.COMPLETED.value:
            raise AppError("RETURN_INVOICE_NOT_COMPLETED", "Chỉ trả hàng theo hóa đơn đã hoàn tất.", 422,
                           {"invoice_id": str(invoice.id), "status": invoice.status})
        if await _has_pending(db, invoice.id):
            raise AppError("RETURN_PENDING_APPROVAL",
                           "Hóa đơn còn phiếu trả đang chờ duyệt, chưa thể lập thêm phiếu trả.", 409,
                           {"invoice_id": str(invoice.id)})

        account = (await db.execute(
            select(Account).where(Account.id == payload.account_id, Account.store_id == store_id)
        )).scalar_one_or_none()
        if account is None:
            raise not_found("Không tìm thấy tài khoản.")
        apply_ops.validate_refund_account(payload.refund_method.value, account)

        refunded = await _refunded_by_detail(db, invoice.id)
        planned = _plan_lines(invoice, payload.lines, refunded)
        if invoice.voucher_id is not None:
            _enforce_full_return(invoice, planned)
        total = sum(i.amount for i in planned if i.line_type != InvoiceLineType.COMBO_PARENT.value)

        store_settings = await lifecycle.load_store_settings(db, store_id)
        threshold = int(store_settings.get("refund_approval_threshold") or 0)
        # Owner decision: a user without `return.approve` (a cashier) needs a manager's approval (store setting
        # `return_staff_requires_approval`, default on); users who can approve are only held by the amount threshold.
        staff_needs_approval = bool(store_settings.get("return_staff_requires_approval", True)) and not actor.can(
            "return.approve")
        needs_approval = staff_needs_approval or (threshold > 0 and total > threshold)

        order = ReturnOrder(
            id=payload.id, store_id=store_id, return_code="", invoice_id=invoice.id, customer_id=invoice.customer_id,
            created_by=actor.user_id, account_id=account.id, return_time=now, total_refund_amount=total,
            refund_method=payload.refund_method.value, reason=payload.reason, request_hash=request_hash,
            status=ReturnStatus.PENDING_APPROVAL.value if needs_approval else ReturnStatus.COMPLETED.value,
        )
        order.items = planned

        if needs_approval:
            order.return_code = await next_document_code(
                db, store_id, apply_ops.CODE_DOC_TYPE, apply_ops.CODE_PREFIX)
            db.add(order)
            audit(db, store_id=store_id, user_id=actor.user_id, module=apply_ops.AUDIT_MODULE, action="CREATE_PENDING",
                  entity="ReturnOrder", entity_id=order.id,
                  summary=f"Lập phiếu trả {order.return_code} chờ duyệt, hoàn {total:,} VNĐ")
            await notify(db, store_id=store_id, event_type="RETURN_PENDING", entity_type="return", entity_id=order.id,
                         permission="return.approve", exclude_user_id=actor.user_id)
        else:
            await apply_ops.apply_return(db, order, invoice, actor_id=actor.user_id, now=now, action="CREATE")
            db.add(order)
        await db.commit()
        return True

    # ------------------------------------------------------------------ duyệt / từ chối
    @staticmethod
    async def approve(db: AsyncSession, actor: Actor, return_id: uuid.UUID) -> ReturnOrder:
        await ensure_writable(db, actor.store_id)
        peek = await load_return(db, actor.store_id, return_id)
        if peek is None:
            raise not_found("Không tìm thấy phiếu trả hàng.")
        invoice = await repository.load_invoice(db, actor.store_id, peek.invoice_id, for_update=True)
        order = await load_return(db, actor.store_id, return_id, for_update=True)
        if invoice is None or order is None:
            raise not_found("Không tìm thấy phiếu trả hàng.")
        # load_return làm mới hóa đơn trong identity map (populate_existing): nạp lại để có đủ dòng chi tiết
        invoice = await repository.load_invoice(db, actor.store_id, peek.invoice_id)
        if order.status != ReturnStatus.PENDING_APPROVAL.value:
            raise AppError("STATE_CONFLICT", "Phiếu trả không ở trạng thái chờ duyệt.", 409,
                           {"status": order.status})
        if order.created_by == actor.user_id:
            raise AppError("RETURN_SELF_APPROVAL", "Người lập phiếu không được tự duyệt phiếu của mình.", 403)
        now = utcnow()
        order.approved_by = actor.user_id
        order.approved_at = now
        await apply_ops.apply_return(db, order, invoice, actor_id=actor.user_id, now=now, action="APPROVE")
        await notify(db, store_id=actor.store_id, event_type="RETURN_APPROVED", entity_type="return",
                     entity_id=order.id, user_ids=[order.created_by])
        await db.commit()
        return await ReturnService._load(db, actor.store_id, return_id)

    @staticmethod
    async def reject(db: AsyncSession, actor: Actor, return_id: uuid.UUID, reason: str) -> ReturnOrder:
        await ensure_writable(db, actor.store_id)
        order = await load_return(db, actor.store_id, return_id, for_update=True)
        if order is None:
            raise not_found("Không tìm thấy phiếu trả hàng.")
        if order.status != ReturnStatus.PENDING_APPROVAL.value:
            raise AppError("STATE_CONFLICT", "Phiếu trả không ở trạng thái chờ duyệt.", 409,
                           {"status": order.status})
        now = utcnow()
        order.status = ReturnStatus.REJECTED.value
        order.rejected_by = actor.user_id
        order.rejected_at = now
        order.reject_reason = reason
        audit(db, store_id=actor.store_id, user_id=actor.user_id, module=apply_ops.AUDIT_MODULE, action="REJECT",
              entity="ReturnOrder", entity_id=order.id, summary=f"Từ chối phiếu trả {order.return_code}: {reason}")
        await notify(db, store_id=actor.store_id, event_type="RETURN_REJECTED", entity_type="return",
                     entity_id=order.id, user_ids=[order.created_by])
        await db.commit()
        return await ReturnService._load(db, actor.store_id, return_id)

    # ------------------------------------------------------------------ đọc
    @staticmethod
    async def get(db: AsyncSession, actor: Actor, return_id: uuid.UUID) -> ReturnOrder:
        return await ReturnService._load(db, actor.store_id, return_id)

    @staticmethod
    async def list(
        db: AsyncSession, actor: Actor, *, status: Optional[str], invoice_id: Optional[uuid.UUID],
        from_date: Optional[date], to_date: Optional[date], limit: int, offset: int,
    ) -> tuple[list[ReturnOrder], int]:
        conditions = [ReturnOrder.store_id == actor.store_id]
        if status is not None:
            conditions.append(ReturnOrder.status == status)
        if invoice_id is not None:
            conditions.append(ReturnOrder.invoice_id == invoice_id)
        start = repository.vn_day_start_utc(from_date) if from_date is not None else None
        end = repository.vn_day_start_utc(to_date, days_after=1) if to_date is not None else None
        if start is not None:
            conditions.append(ReturnOrder.return_time >= start)
        if end is not None:
            conditions.append(ReturnOrder.return_time < end)
        total = int((await db.execute(select(func.count(ReturnOrder.id)).where(*conditions))).scalar_one())
        rows = (await db.execute(
            select(ReturnOrder)
            .options(selectinload(ReturnOrder.creator), selectinload(ReturnOrder.invoice))
            .where(*conditions).order_by(ReturnOrder.return_time.desc(), ReturnOrder.id)
            .limit(limit).offset(offset)
        )).scalars().all()
        return list(rows), total

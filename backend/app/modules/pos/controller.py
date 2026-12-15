from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Literal, Optional

from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.pagination import Page, build_page, clamp_limit, decode_cursor
from app.db.enum import InvoiceStatus, PaymentMethod
from app.db.models.user import User
from app.dependencies.auth import require_permission
from app.dependencies.db import get_db
from app.modules.pos import mappers
from app.modules.pos.actor import Actor
from app.modules.pos.checkout import CheckoutService
from app.modules.pos.invoices import InvoiceService
from app.modules.pos.schemas import (
    CancelPendingRequest, CheckoutRequest, ConfirmPaymentRequest, InvoiceResponse, InvoiceSummaryResponse,
    PaymentInput, PaymentOptionResponse, ReceiptResponse, StockLevelResponse,
)
from app.modules.pos.stock import sellable_quantities
from app.services.ledger import utcnow, vn_date

router = APIRouter(prefix="/pos", tags=["POS (Bán hàng & thanh toán)"])

Seller = Annotated[User, Depends(require_permission("sale.create"))]
PaymentConfirmer = Annotated[User, Depends(require_permission("payment.confirm_manual"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]


@router.get("/payment-options", response_model=list[PaymentOptionResponse],
            summary="Tài khoản nhận tiền (không kèm số dư)")
async def payment_options(user: Seller, db: DbSession):
    """Quyền: `sale.create`. Chỉ tài khoản đang hoạt động; STAFF không thấy số dư."""
    return await InvoiceService.payment_options(db, user.store_id)


@router.get("/stock", response_model=list[StockLevelResponse], summary="Tồn bán được của sản phẩm (bảng chọn hàng)")
async def stock_levels(
    user: Seller, db: DbSession,
    product_ids: Annotated[list[uuid.UUID], Query(min_length=1, max_length=100)],
):
    """
    Quyền: `sale.create`. Số lượng chốt đơn sẽ nhận nếu bán ngay bây giờ: không tính lô đã hết hạn, combo tính theo
    thành phần (số bộ trọn), sản phẩm ngừng bán là 0, `null` là không giới hạn (dịch vụ).
    Chỉ để hiển thị: tồn có thể đổi trước khi chốt, chốt đơn vẫn kiểm lại. Mã không thuộc cửa hàng bị bỏ qua.
    """
    levels = await sellable_quantities(db, user.store_id, product_ids, vn_date(utcnow()))
    return [StockLevelResponse(product_id=product_id, sellable_quantity=q) for product_id, q in levels.items()]


@router.post("/checkout", response_model=InvoiceResponse, status_code=status.HTTP_201_CREATED,
             summary="Chốt đơn bán hàng (trừ kho, thu tiền, thanh toán đủ 100%)")
async def checkout(payload: CheckoutRequest, response: Response, user: Seller, db: DbSession):
    """
    Quyền: `sale.create` (`price.override`, `discount.manual` cho sửa giá / giảm giá thủ công).
    - Lần đầu: HTTP 201. Gửi lại cùng `id` và cùng nội dung (mạng chập chờn): HTTP 200, trả hóa đơn cũ.
    - Cùng `id` khác nội dung: 409 `DUPLICATE_REQUEST`.
    - Có khoản VIETQR/BANK_TRANSFER: hóa đơn `PENDING_PAYMENT`, tồn đã trừ; ngược lại `COMPLETED` ngay.
    """
    invoice, created = await CheckoutService.checkout(db, Actor.from_user(user), payload)
    if not created:
        response.status_code = status.HTTP_200_OK
    return mappers.to_response(invoice)


@router.get("/invoices", response_model=Page[InvoiceSummaryResponse], summary="Danh sách hóa đơn")
async def list_invoices(
    user: Seller, db: DbSession,
    invoice_status: Optional[InvoiceStatus] = Query(None, alias="status"),
    customer_id: Optional[uuid.UUID] = None,
    created_by: Optional[uuid.UUID] = Query(None, description="Người lập (chỉ MANAGER/ADMIN lọc được)"),
    from_date: Optional[date] = Query(None, alias="from", description="Từ ngày (YYYY-MM-DD, giờ Việt Nam)"),
    to_date: Optional[date] = Query(None, alias="to", description="Đến ngày (YYYY-MM-DD, giờ Việt Nam)"),
    q: Optional[str] = Query(None, description="Tìm theo mã hóa đơn, serial, số điện thoại khách"),
    product_id: Optional[uuid.UUID] = Query(None, description="Hóa đơn có dòng bán sản phẩm này (kể cả dòng con combo)"),
    payment_method: Optional[PaymentMethod] = Query(
        None, description="Hóa đơn có khoản thanh toán đã xác nhận bằng phương thức này"),
    date_basis: Literal["created", "completed"] = Query(
        "created", description="Mốc ngày cho from/to và sắp xếp: created_time hoặc completed_at (khớp /reports)"),
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    """Quyền: `sale.create`. STAFF chỉ thấy hóa đơn của mình; MANAGER/ADMIN thấy tất cả."""
    limit = clamp_limit(limit)
    offset = decode_cursor(cursor)
    rows, total = await InvoiceService.list_invoices(
        db, Actor.from_user(user), status=invoice_status.value if invoice_status else None,
        customer_id=customer_id, created_by=created_by, from_date=from_date, to_date=to_date, q=q,
        limit=limit + 1, offset=offset, product_id=product_id,
        payment_method=payment_method.value if payment_method else None,
        date_basis=date_basis,
    )
    return build_page([mappers.to_summary(r) for r in rows], limit, offset, total)


@router.get("/invoices/{invoice_id}", response_model=InvoiceResponse, summary="Chi tiết hóa đơn")
async def get_invoice(invoice_id: uuid.UUID, user: Seller, db: DbSession):
    """Quyền: `sale.create`. Hóa đơn chờ quá hạn được hủy ngay khi truy cập."""
    return mappers.to_response(await InvoiceService.get_invoice(db, Actor.from_user(user), invoice_id))


@router.post("/invoices/{invoice_id}/payments", response_model=InvoiceResponse,
             status_code=status.HTTP_201_CREATED, summary="Thêm khoản thanh toán cho phần còn thiếu")
async def add_payment(invoice_id: uuid.UUID, payload: PaymentInput, user: Seller, db: DbSession):
    """Quyền: `sale.create`. Chỉ khi hóa đơn `PENDING_PAYMENT`; số tiền không vượt phần còn thiếu."""
    return mappers.to_response(await InvoiceService.add_payment(db, Actor.from_user(user), invoice_id, payload))


@router.post("/invoices/{invoice_id}/payments/{payment_id}/cancel", response_model=InvoiceResponse,
             summary="Hủy khoản chuyển khoản đang chờ (đổi phương thức)")
async def cancel_payment(invoice_id: uuid.UUID, payment_id: uuid.UUID, user: Seller, db: DbSession):
    """Quyền: `sale.create`. Chỉ hủy được khoản đang chờ của hóa đơn `PENDING_PAYMENT`."""
    return mappers.to_response(
        await InvoiceService.cancel_payment(db, Actor.from_user(user), invoice_id, payment_id))


@router.post("/invoices/{invoice_id}/payments/{payment_id}/confirm", response_model=InvoiceResponse,
             summary="Xác nhận thủ công khoản chuyển khoản")
async def confirm_payment(
    invoice_id: uuid.UUID, payment_id: uuid.UUID, user: PaymentConfirmer, db: DbSession,
    payload: Optional[ConfirmPaymentRequest] = None,
):
    """Quyền: `payment.confirm_manual`. Ghi tiền vào tài khoản nhận; đủ 100% thì hóa đơn `COMPLETED`."""
    note = payload.note if payload else None
    return mappers.to_response(
        await InvoiceService.confirm_payment(db, Actor.from_user(user), invoice_id, payment_id, note))


@router.post("/invoices/{invoice_id}/cancel-pending", response_model=InvoiceResponse,
             summary="Hủy hóa đơn đang chờ thanh toán")
async def cancel_pending(invoice_id: uuid.UUID, payload: CancelPendingRequest, user: Seller, db: DbSession):
    """
    Quyền: `sale.create` (người lập), MANAGER/ADMIN hủy được đơn của mọi người.
    Hoàn tồn, hoàn khoản đã thu, trả voucher và điểm. Hóa đơn `COMPLETED`: 409 `INVOICE_COMPLETED_IMMUTABLE`.
    """
    return mappers.to_response(
        await InvoiceService.cancel_pending(db, Actor.from_user(user), invoice_id, payload.reason))


@router.get("/invoices/{invoice_id}/receipt", response_model=ReceiptResponse,
            summary="Dữ liệu biên lai có cấu trúc")
async def get_receipt(invoice_id: uuid.UUID, user: Seller, db: DbSession):
    """Quyền: `sale.create`. Ứng dụng vẽ dữ liệu này thành ảnh/PDF để chia sẻ."""
    invoice, store = await InvoiceService.receipt(db, Actor.from_user(user), invoice_id)
    return mappers.to_receipt(invoice, store)

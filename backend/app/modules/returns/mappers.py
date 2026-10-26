from __future__ import annotations

from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.modules.returns.schemas import ReturnLineResponse, ReturnResponse, ReturnSummaryResponse


def to_line(item: ReturnOrderDetail) -> ReturnLineResponse:
    return ReturnLineResponse(
        id=item.id, line_no=item.line_no, line_type=item.line_type, invoice_detail_id=item.invoice_detail_id,
        product_id=item.product_id, product_name=item.product.name, sku=item.product.sku or "",
        batch_id=item.batch_id, quantity=item.quantity, refund_price=item.refund_price, amount=item.amount,
        restock=item.restock, serial=item.serial_number, reason=item.reason,
    )


def _summary_fields(order: ReturnOrder) -> dict:
    return dict(
        id=order.id, return_code=order.return_code, invoice_id=order.invoice_id,
        invoice_code=order.invoice.invoice_code, status=order.status,
        total_refund_amount=order.total_refund_amount, refund_method=order.refund_method,
        account_id=order.account_id, created_by=order.created_by,
        created_by_name=getattr(order.creator, "full_name", None), return_time=order.return_time,
        reason=order.reason,
    )


def to_summary(order: ReturnOrder) -> ReturnSummaryResponse:
    return ReturnSummaryResponse(**_summary_fields(order))


def to_response(order: ReturnOrder) -> ReturnResponse:
    return ReturnResponse(
        **_summary_fields(order), account_name=order.account.name, customer_id=order.customer_id,
        approved_by=order.approved_by, approved_at=order.approved_at, rejected_by=order.rejected_by,
        rejected_at=order.rejected_at, reject_reason=order.reject_reason,
        loyalty_points_reversed=order.loyalty_points_reversed, loyalty_points_restored=order.loyalty_points_restored,
        lines=[to_line(i) for i in order.items],
    )

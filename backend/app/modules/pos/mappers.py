"""Chuyển đối tượng hóa đơn (đã nạp đủ quan hệ) sang schema phản hồi."""
from __future__ import annotations

from typing import Optional

from app.db.enum import PaymentStatus
from app.db.models.invoice import Invoice, InvoiceDetail, InvoicePayment
from app.db.models.store import Store
from app.modules.pos import payments as payment_ops
from app.modules.pos.schemas import (
    BuyerInput, InvoiceLineResponse, InvoiceResponse, InvoiceSummaryResponse, PaymentResponse, ReceiptLine, ReceiptPayment,
    ReceiptResponse, ReceiptStore,
)


def to_payment(payment: InvoicePayment) -> PaymentResponse:
    response = PaymentResponse(
        id=payment.id, method=payment.payment_method, account_id=payment.account_id,
        account_name=payment.account.name, payment_amount=payment.payment_amount,
        tendered_amount=payment.tendered_amount, change_amount=payment.change_amount,
        payment_fee=payment.payment_fee, status=payment.status, confirmation_source=payment.confirmation_source,
        confirmed_at=payment.confirmed_at, confirmed_by=payment.confirmed_by, expires_at=payment.expires_at,
        transfer_code=payment.transfer_code,
    )
    if payment.transfer_code and payment.status == PaymentStatus.PENDING.value:
        qr = payment_ops.qr_payload(payment.account, payment)
        response.qr_payload = qr["qr_payload"]
        response.bank_code = qr["bank_code"]
        response.account_number = qr["account_number"]
        response.account_holder = qr["account_name"]
        response.transfer_content = qr["transfer_content"]
    return response


def to_line(detail: InvoiceDetail) -> InvoiceLineResponse:
    return InvoiceLineResponse(
        id=detail.id, line_no=detail.line_no, line_type=detail.line_type, parent_id=detail.parent_detail_id,
        product_id=detail.product_id, product_name=detail.product.name, sku=detail.product.sku,
        unit=detail.product.unit, batch_id=detail.batch_id, quantity=detail.quantity,
        list_price=detail.list_price, selling_price=detail.selling_price,
        price_override_reason=detail.price_override_reason, discount_amount=detail.discount_amount,
        amount=detail.amount, serial=detail.serial_number, warranty_days=detail.warranty_days,
        warranty_start_date=detail.warranty_start_date, warranty_end_date=detail.warranty_end_date,
        returned_quantity=detail.returned_quantity,
    )


def _summary_fields(invoice: Invoice) -> dict:
    return dict(
        id=invoice.id, invoice_code=invoice.invoice_code, status=invoice.status,
        return_status=invoice.return_status, created_by=invoice.created_by,
        created_by_name=invoice.creator.full_name, customer_id=invoice.customer_id,
        customer_name=invoice.customer.name if invoice.customer else None,
        total_amount=invoice.total_amount, discount_amount=invoice.discount_amount,
        payment_amount=invoice.payment_amount, paid_amount=invoice.paid_amount,
        created_time=invoice.created_time, completed_at=invoice.completed_at,
        pending_expires_at=invoice.pending_expires_at,
    )


def to_summary(invoice: Invoice) -> InvoiceSummaryResponse:
    return InvoiceSummaryResponse(**_summary_fields(invoice))


def _buyer(invoice: Invoice) -> Optional[BuyerInput]:
    if invoice.buyer_name is None:
        return None
    return BuyerInput.model_construct(
        type=invoice.buyer_type or "company", name=invoice.buyer_name, tax_code=invoice.buyer_tax_code,
        address=invoice.buyer_address, email=invoice.buyer_email)


def to_response(invoice: Invoice) -> InvoiceResponse:
    return InvoiceResponse(
        **_summary_fields(invoice),
        device_id=invoice.device_id, voucher_id=invoice.voucher_id, voucher_code=invoice.voucher_code_snapshot,
        voucher_discount_amount=invoice.voucher_discount_amount,
        manual_discount_amount=invoice.manual_discount_amount,
        loyalty_discount_amount=invoice.loyalty_discount_amount,
        manual_discount_reason=invoice.manual_discount_reason,
        remaining_amount=invoice.payment_amount - invoice.paid_amount if invoice.is_pending else 0,
        loyalty_points_earned=invoice.loyalty_points_earned,
        loyalty_points_redeemed=invoice.loyalty_points_redeemed,
        cancelled_at=invoice.cancelled_at, cancelled_by=invoice.cancelled_by, cancel_reason=invoice.cancel_reason,
        note=invoice.note, buyer=_buyer(invoice), lines=[to_line(d) for d in invoice.details],
        payments=[to_payment(p) for p in invoice.payments],
    )


def to_receipt(invoice: Invoice, store: Store) -> ReceiptResponse:
    footer = (store.settings or {}).get("receipt", {}).get("footer")
    return ReceiptResponse(
        store=ReceiptStore(name=store.name, phone=store.phone, address=store.address, tax_code=store.tax_code),
        invoice_code=invoice.invoice_code, status=invoice.status, created_time=invoice.created_time,
        completed_at=invoice.completed_at, cashier_name=invoice.creator.full_name,
        customer_name=invoice.customer.name if invoice.customer else None,
        lines=[
            ReceiptLine(
                line_no=d.line_no, line_type=d.line_type, product_name=d.product.name, sku=d.product.sku,
                unit=d.product.unit, quantity=d.quantity, selling_price=d.selling_price,
                discount_amount=d.discount_amount, amount=d.amount, serial=d.serial_number,
                warranty_end_date=d.warranty_end_date,
            ) for d in invoice.details
        ],
        total_amount=invoice.total_amount, voucher_discount_amount=invoice.voucher_discount_amount,
        manual_discount_amount=invoice.manual_discount_amount,
        loyalty_discount_amount=invoice.loyalty_discount_amount, discount_amount=invoice.discount_amount,
        payment_amount=invoice.payment_amount, paid_amount=invoice.paid_amount,
        payments=[
            ReceiptPayment(
                method=p.payment_method, account_name=p.account.name, amount=p.payment_amount,
                tendered_amount=p.tendered_amount, change_amount=p.change_amount, status=p.status,
            ) for p in invoice.payments if p.status in (PaymentStatus.PENDING.value, PaymentStatus.CONFIRMED.value)
        ],
        footer=footer,
    )

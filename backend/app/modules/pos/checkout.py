"""Chốt đơn bán hàng: một giao dịch nguyên tử gồm kiểm tồn, trừ kho, giảm giá, thanh toán và ghi sổ (M5).

Thứ tự khóa: sản phẩm → lô → tài khoản → mã chứng từ → voucher / điểm khách (cùng chiều với hủy và hết hạn).
"""
from __future__ import annotations

import hashlib
import itertools
import json
import uuid
from datetime import datetime, timedelta
from typing import Optional

from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.core.ids import new_uuid7
from app.core.limits import MAX_MONEY_VND
from app.db.enum import InvoiceLineType, InvoiceStatus, StockMovementType, VatReductionStatus
from app.db.models.customer import Customer
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.product import InventoryBatch, Product
from app.db.models.tax import TaxCategory
from app.modules.pos import lifecycle, payments as payment_ops, repository
from app.modules.pos.actor import Actor
from app.modules.pos.cart import build_cart, serial_pairs
from app.modules.pos.discounts import AppliedDiscounts, resolve_discounts
from app.modules.pos.identifiers import new_transfer_code, next_invoice_code
from app.modules.pos.pricing import CartLine, allocate_proportional, cart_total, distribute_discount, quantity_weight
from app.modules.pos.schemas import CheckoutRequest, PaymentInput
from app.modules.pos.stock import (
    allocate_stock, combo_components, ensure_serials_available, lock_batches_of_products, lock_products,
)
from app.services.audit import audit
from app.services.ledger import VN_TZ, post_stock_movement, utcnow
from app.services.loyalty import adjust_points
from app.services.subscription import ensure_writable
from app.services.vouchers import consume_voucher

PG_UNIQUE_VIOLATION = "23505"


def compute_request_hash(payload: CheckoutRequest) -> str:
    """SHA-256 nội dung request, phân biệt 'gửi lại cùng nội dung' với 'cùng id khác nội dung' (SYSTEM_SPEC 4.7)."""
    canonical = json.dumps(payload.model_dump(mode="json"), sort_keys=True, separators=(",", ":"),
                           ensure_ascii=False)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def _is_unique_violation(exc: IntegrityError) -> bool:
    orig = exc.orig
    return (getattr(orig, "sqlstate", None) or getattr(orig, "pgcode", None)) == PG_UNIQUE_VIOLATION


class CheckoutService:
    @staticmethod
    async def checkout(db: AsyncSession, actor: Actor, payload: CheckoutRequest) -> tuple[Invoice, bool]:
        """Trả về (hóa đơn, created); created = False khi là request gửi lại cùng nội dung."""
        request_hash = compute_request_hash(payload)
        replay = await CheckoutService._find_replay(db, actor.store_id, payload.id, request_hash)
        if not replay:
            try:
                if await CheckoutService._create(db, actor, payload, request_hash):
                    return await CheckoutService._load(db, actor.store_id, payload.id), True
            except IntegrityError as exc:
                await db.rollback()
                if not _is_unique_violation(exc):
                    raise
                # Hai request cùng id tới đồng thời: request sau đọc lại hóa đơn của request trước
                if not await CheckoutService._find_replay(db, actor.store_id, payload.id, request_hash):
                    raise AppError("STATE_CONFLICT",
                                   "Dữ liệu vừa được thay đổi bởi thao tác khác, vui lòng gửi lại hóa đơn.", 409)
        return await CheckoutService._load(db, actor.store_id, payload.id), False

    @staticmethod
    async def _load(db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID) -> Invoice:
        invoice = await repository.load_invoice(db, store_id, invoice_id)
        if invoice is None:
            raise AppError("NOT_FOUND", "Không tìm thấy hóa đơn.", 404)
        return invoice

    @staticmethod
    async def _find_replay(
        db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID, request_hash: str
    ) -> bool:
        row = (await db.execute(
            select(Invoice.store_id, Invoice.request_hash).where(Invoice.id == invoice_id)
        )).first()
        if row is None:
            return False
        if row.store_id != store_id or row.request_hash != request_hash:
            raise AppError("DUPLICATE_REQUEST", "Mã hóa đơn này đã được dùng với nội dung khác.", 409,
                           {"id": str(invoice_id)})
        return True

    # ==========================================
    # GIAO DỊCH CHỐT ĐƠN
    # ==========================================
    @staticmethod
    def _buyer_columns(payload: CheckoutRequest) -> dict:
        """Invoice columns of the buyer block; empty for a retail sale."""
        buyer = payload.buyer
        if buyer is None:
            return {}
        return dict(buyer_type=buyer.type, buyer_name=buyer.name, buyer_tax_code=buyer.tax_code,
                    buyer_address=buyer.address, buyer_email=buyer.email)

    @staticmethod
    async def _create(db: AsyncSession, actor: Actor, payload: CheckoutRequest, request_hash: str) -> bool:
        """Ghi hóa đơn và commit. False: hóa đơn cùng id đã được request trước đó ghi xong (gửi lại)."""
        store_id = actor.store_id
        await ensure_writable(db, store_id)
        now = utcnow()
        store_settings = await lifecycle.load_store_settings(db, store_id)
        await CheckoutService._ensure_customer(db, store_id, payload.customer_id)

        # 1. Khóa sản phẩm và lô; yêu cầu gửi trùng đồng thời chờ ở đây tới khi request trước commit
        components = await combo_components(db, (i.product_id for i in payload.items))
        product_ids = {i.product_id for i in payload.items}
        product_ids |= {c.component_product_id for cs in components.values() for c in cs}
        products = await lock_products(db, store_id, product_ids)
        if await CheckoutService._find_replay(db, store_id, payload.id, request_hash):
            await db.rollback()
            return False
        batches = await lock_batches_of_products(
            db, store_id, (p.id for p in products.values() if p.track_expiry))

        # 2. Giá, giảm giá, thanh toán (mọi kiểm tra không ghi trước khi đụng sổ)
        lines = build_cart(actor, payload.items, products, components)
        total_amount = cart_total(lines)
        if total_amount > MAX_MONEY_VND:
            raise AppError("VALIDATION_FAILED", "Tổng tiền hàng vượt quá giới hạn cho phép.", 400,
                           {"fields": [{"field": "items", "message": "amount_limit_exceeded"}],
                            "max_amount": MAX_MONEY_VND})
        discounts = await resolve_discounts(db, actor, payload, total_amount, store_settings)
        distribute_discount(lines, discounts.total)
        payment_amount = total_amount - discounts.total
        CheckoutService._ensure_paid_in_full(payload.payments, payment_amount)
        accounts = await payment_ops.lock_accounts(db, store_id, (p.account_id for p in payload.payments))
        for spec in payload.payments:
            payment_ops.validate_account(spec.method, accounts[spec.account_id])
        await ensure_serials_available(db, store_id, serial_pairs(lines))
        tax_rates = await CheckoutService._tax_rates(db, products.values())

        # 3. Ghi hóa đơn, dòng, kho
        invoice = Invoice(
            id=payload.id, store_id=store_id, invoice_code=await next_invoice_code(db, store_id, now),
            device_id=payload.device_id, created_by=actor.user_id, customer_id=payload.customer_id,
            voucher_id=discounts.voucher.id if discounts.voucher else None,
            voucher_code_snapshot=discounts.voucher.code if discounts.voucher else None,
            created_time=now, total_amount=total_amount, voucher_discount_amount=discounts.voucher_amount,
            manual_discount_amount=discounts.manual_amount, loyalty_discount_amount=discounts.loyalty_amount,
            discount_amount=discounts.total, payment_amount=payment_amount, paid_amount=0,
            loyalty_points_redeemed=discounts.loyalty_points, status=InvoiceStatus.PENDING_PAYMENT.value,
            manual_discount_reason=discounts.manual_reason, note=payload.note, request_hash=request_hash,
            **CheckoutService._buyer_columns(payload),
        )
        db.add(invoice)
        await db.flush()
        CheckoutService._add_lines(db, invoice, lines, batches, tax_rates, now=now, actor_id=actor.user_id)

        if discounts.voucher is not None:
            await consume_voucher(db, store_id, discounts.voucher.id)
        if discounts.loyalty_points > 0:
            await adjust_points(db, store_id, payload.customer_id, -discounts.loyalty_points)

        # 4. Thanh toán: khoản tại quầy ghi sổ ngay, chuyển khoản chờ xác nhận
        expires_at = now + lifecycle.pending_timeout(store_settings)
        await CheckoutService._add_payments(db, invoice, payload.payments, accounts, expires_at, now)
        await db.flush()
        invoice = await repository.load_invoice(db, store_id, invoice.id, for_update=True)
        invoice.pending_expires_at = expires_at
        await lifecycle.settle_invoice(db, invoice, accounts, now=now, actor_id=actor.user_id)

        audit(db, store_id=store_id, user_id=actor.user_id, module=lifecycle.AUDIT_MODULE, action="CREATE",
              entity="Invoice", entity_id=invoice.id,
              summary=(f"Chốt đơn {invoice.invoice_code}: tổng {total_amount:,}, giảm {discounts.total:,}, "
                       f"phải thu {payment_amount:,}, trạng thái {invoice.status}"))
        CheckoutService._audit_exceptions(db, invoice, lines, discounts, actor)
        await db.commit()
        return True

    @staticmethod
    async def _ensure_customer(db: AsyncSession, store_id: uuid.UUID, customer_id: Optional[uuid.UUID]) -> None:
        if customer_id is None:
            return
        found = (await db.execute(
            select(Customer.id).where(Customer.id == customer_id, Customer.store_id == store_id,
                                      Customer.is_deleted.is_(False))
        )).first()
        if found is None:
            raise AppError("NOT_FOUND", "Không tìm thấy khách hàng trong cửa hàng", 404)

    @staticmethod
    def _ensure_paid_in_full(specs: list[PaymentInput], payment_amount: int) -> None:
        """Tổng các khoản thanh toán bằng đúng số phải trả, không ghi nợ (BR-POS-06)."""
        paid_total = sum(spec.amount for spec in specs)
        if paid_total != payment_amount:
            raise AppError("PAYMENT_NOT_FULL", "Tổng các khoản thanh toán phải bằng đúng số tiền phải trả.", 422,
                           {"payment_amount": payment_amount, "paid_total": paid_total})

    @staticmethod
    async def _tax_rates(db: AsyncSession, products) -> dict[str, TaxCategory]:
        codes = {p.tax_category_code for p in products}
        rows = (await db.execute(select(TaxCategory).where(TaxCategory.id.in_(codes)))).scalars().all()
        return {row.id: row for row in rows}

    # ==========================================
    # DÒNG HÓA ĐƠN VÀ KHO
    # ==========================================
    @staticmethod
    def _add_lines(
        db: AsyncSession, invoice: Invoice, lines: list[CartLine], batches: dict[uuid.UUID, list[InventoryBatch]],
        tax_rates: dict[str, TaxCategory], *, now: datetime, actor_id: uuid.UUID,
    ) -> None:
        line_numbers = itertools.count(1)
        today = now.astimezone(VN_TZ).date()

        def add_leaf(
            *, line_type: InvoiceLineType, parent_id: Optional[uuid.UUID], product: Product, quantity,
            list_price: int, selling_price: int, discount: int, amount: int,
            override_reason: Optional[str] = None, serial: Optional[str] = None,
        ) -> None:
            tracked = product.is_inventory_tracked
            pieces = (allocate_stock(product, batches.get(product.id, []), quantity, today)
                      if tracked else [(None, quantity)])
            weights = [quantity_weight(piece_qty) for _, piece_qty in pieces]
            piece_amounts = allocate_proportional(amount, weights)
            piece_discounts = allocate_proportional(discount, weights)
            tax = tax_rates[product.tax_category_code]
            for (batch, piece_qty), piece_amount, piece_discount in zip(pieces, piece_amounts, piece_discounts):
                line_no = next(line_numbers)
                if tracked:
                    post_stock_movement(
                        db, product=product, quantity=-piece_qty, movement_type=StockMovementType.SALE_OUT.value,
                        unit_cost=product.average_cost, ref_type=payment_ops.INVOICE_REF_TYPE, ref_id=invoice.id,
                        created_by=actor_id, batch=batch, occurred_at=now + timedelta(microseconds=line_no),
                    )
                db.add(InvoiceDetail(
                    id=new_uuid7(), invoice_id=invoice.id, line_no=line_no, line_type=line_type.value,
                    parent_detail_id=parent_id, product_id=product.id, batch_id=batch.id if batch else None,
                    quantity=piece_qty, list_price=list_price, selling_price=selling_price,
                    price_override_reason=override_reason, cost_price=product.average_cost,
                    discount_amount=piece_discount, amount=piece_amount, tax_category_code=tax.id,
                    vat_rate_snapshot=tax.vat_rate, pit_rate_snapshot=tax.pit_rate, serial_number=serial,
                    vat_reduction_eligible=product.vat_reduction_status == VatReductionStatus.ELIGIBLE,  # M11: chụp lúc bán
                    warranty_days=product.warranty_days if product.track_warranty else 0,
                ))

        for line in lines:
            if not line.is_combo:
                add_leaf(line_type=InvoiceLineType.NORMAL, parent_id=None, product=line.product,
                         quantity=line.quantity, list_price=line.list_price, selling_price=line.unit_price,
                         discount=line.discount, amount=line.amount, override_reason=line.override_reason,
                         serial=line.serial)
                continue
            parent_id = new_uuid7()
            tax = tax_rates[line.product.tax_category_code]
            db.add(InvoiceDetail(
                id=parent_id, invoice_id=invoice.id, line_no=next(line_numbers),
                line_type=InvoiceLineType.COMBO_PARENT.value, product_id=line.product.id,
                quantity=line.quantity, list_price=line.list_price, selling_price=line.unit_price,
                price_override_reason=line.override_reason, discount_amount=line.discount, amount=line.amount,
                tax_category_code=tax.id, vat_rate_snapshot=tax.vat_rate, pit_rate_snapshot=tax.pit_rate,
            ))
            for child in line.children:
                add_leaf(line_type=InvoiceLineType.COMBO_CHILD, parent_id=parent_id, product=child.product,
                         quantity=child.quantity, list_price=child.list_price, selling_price=child.list_price,
                         discount=child.discount, amount=child.amount)

    # ==========================================
    # THANH TOÁN
    # ==========================================
    @staticmethod
    async def _add_payments(
        db: AsyncSession, invoice: Invoice, specs: list[PaymentInput], accounts: dict, expires_at: datetime,
        now: datetime,
    ) -> None:
        for spec in specs:
            transfer = spec.method in payment_ops.TRANSFER_METHODS
            db.add(payment_ops.new_payment(
                payment_id=spec.id, invoice=invoice, account=accounts[spec.account_id], method=spec.method,
                amount=spec.amount, tendered_amount=spec.tendered_amount,
                transfer_code=await new_transfer_code(db, invoice.store_id) if transfer else None,
                expires_at=expires_at if transfer else None, now=now,
            ))
            await db.flush()  # mã chuyển khoản kế tiếp phải thấy mã vừa sinh

    @staticmethod
    def _audit_exceptions(
        db: AsyncSession, invoice: Invoice, lines: list[CartLine], discounts: AppliedDiscounts, actor: Actor,
    ) -> None:
        """Sửa giá và giảm giá thủ công là thao tác bắt buộc ghi nhật ký (M5-R1, BR-SEC-05)."""
        for line in lines:
            if line.override_reason:
                audit(db, store_id=invoice.store_id, user_id=actor.user_id, module=lifecycle.AUDIT_MODULE,
                      action="PRICE_OVERRIDE", entity="Invoice", entity_id=invoice.id,
                      summary=(f"{invoice.invoice_code}: sửa giá {line.product.name} "
                               f"{line.list_price:,} → {line.unit_price:,}. Lý do: {line.override_reason}"))
        if discounts.manual_amount > 0:
            audit(db, store_id=invoice.store_id, user_id=actor.user_id, module=lifecycle.AUDIT_MODULE,
                  action="MANUAL_DISCOUNT", entity="Invoice", entity_id=invoice.id,
                  summary=f"{invoice.invoice_code}: giảm thủ công {discounts.manual_amount:,}. "
                          f"Lý do: {discounts.manual_reason}")

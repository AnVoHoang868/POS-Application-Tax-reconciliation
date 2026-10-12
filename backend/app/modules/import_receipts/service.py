from __future__ import annotations

import hashlib
import json
import uuid
from collections import defaultdict
from datetime import date, datetime, time, timedelta, timezone
from decimal import Decimal
from typing import Iterable, Optional

from fastapi import status
from sqlalchemy import select, func, and_, tuple_
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import aliased, joinedload, selectinload

from app.core.errors import AppError, not_found
from app.core.ids import new_uuid7
from app.core.limits import MAX_MONEY_VND, MAX_STOCK_QUANTITY
from app.db.enum import (
    AccountStatus,
    AccountTxnType,
    ImportReceiptStatus,
    ProductType,
    StockMovementType,
    SupplierDebtStatus,
    SupplierStatus,
)
from app.db.models.account import Account
from app.db.models.debt import SupplierDebt
from app.db.models.inventory import Supplier, ImportReceipt, ImportReceiptDetail
from app.db.models.product import Product, InventoryBatch, StockMovement
from app.db.models.user import User
from app.modules.import_receipts.schemas import (
    ImportReceiptCreate,
    ImportReceiptResponse,
    ImportReceiptDetailResponse,
    ImportReceiptLineResponse,
    ImportReceiptDebtResponse,
    SupplierBrief,
)
from app.modules.suppliers.service import SupplierService
from app.services.audit import audit
from app.services.ledger import (
    VN_TZ,
    utcnow,
    round_vnd,
    next_document_code,
    post_stock_movement,
    post_transaction,
    ensure_balance_sufficient,
)

REF_TYPE = "IMPORT_RECEIPT"
DOC_TYPE = "IMPORT_RECEIPT"
CODE_PREFIX = "PN"
IMPORT_TIME_MAX_BACKDATE = timedelta(days=30)  # [NHÁP] M3-R5
IMPORT_TIME_CLOCK_SKEW = timedelta(minutes=5)
PG_UNIQUE_VIOLATION = "23505"


def compute_request_hash(payload: ImportReceiptCreate) -> str:
    """
    SHA-256 của nội dung request đúng như máy khách gửi (không gồm giá trị máy chủ tự điền),
    dùng để phân biệt 'gửi lại cùng nội dung' và 'cùng id khác nội dung' (SYSTEM_SPEC 4.7).
    """
    canonical = {
        "supplier_id": payload.supplier_id,
        "import_time": payload.import_time.astimezone(timezone.utc).isoformat() if payload.import_time else None,
        "lines": [
            {
                "product_id": str(line.product_id),
                "quantity": f"{line.quantity:.3f}",
                "unit_price": line.unit_price,
                "batch_code": line.batch_code,
                "expiry_date": line.expiry_date.isoformat() if line.expiry_date else None,
            }
            for line in payload.lines
        ],
        "paid_amount": payload.paid_amount,
        "account_id": str(payload.account_id) if payload.account_id else None,
        "due_date": payload.due_date.isoformat() if payload.due_date else None,
        "note": payload.note,
    }
    raw = json.dumps(canonical, sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


def _is_unique_violation(exc: IntegrityError) -> bool:
    orig = exc.orig
    return (getattr(orig, "sqlstate", None) or getattr(orig, "pgcode", None)) == PG_UNIQUE_VIOLATION


class ImportReceiptService:
    # ==========================================
    # ROW LOCKS (thứ tự cố định: supplier → products → batches → account → debt)
    # ==========================================
    @staticmethod
    async def _lock_products(
        db: AsyncSession, store_id: uuid.UUID, product_ids: Iterable[uuid.UUID]
    ) -> dict[uuid.UUID, Product]:
        ids = sorted(set(product_ids), key=str)
        rows = await db.execute(
            select(Product)
            .where(Product.id.in_(ids), Product.store_id == store_id)
            .order_by(Product.id)
            .with_for_update()
            .execution_options(populate_existing=True)
        )
        return {p.id: p for p in rows.scalars().all()}

    @staticmethod
    async def _lock_batches_by_code(
        db: AsyncSession, store_id: uuid.UUID, keys: Iterable[tuple[uuid.UUID, str]]
    ) -> dict[tuple[uuid.UUID, str], InventoryBatch]:
        keys = list(keys)
        if not keys:
            return {}
        rows = await db.execute(
            select(InventoryBatch)
            .where(
                InventoryBatch.store_id == store_id,
                tuple_(InventoryBatch.product_id, InventoryBatch.batch_code).in_(keys),
            )
            .order_by(InventoryBatch.product_id, InventoryBatch.batch_code)
            .with_for_update()
            .execution_options(populate_existing=True)
        )
        return {(b.product_id, b.batch_code): b for b in rows.scalars().all()}

    @staticmethod
    async def _lock_batches_by_id(
        db: AsyncSession, store_id: uuid.UUID, batch_ids: Iterable[uuid.UUID]
    ) -> dict[uuid.UUID, InventoryBatch]:
        ids = list(set(batch_ids))
        if not ids:
            return {}
        rows = await db.execute(
            select(InventoryBatch)
            .where(InventoryBatch.store_id == store_id, InventoryBatch.id.in_(ids))
            .order_by(InventoryBatch.product_id, InventoryBatch.batch_code)
            .with_for_update()
            .execution_options(populate_existing=True)
        )
        return {b.id: b for b in rows.scalars().all()}

    @staticmethod
    async def _lock_account(db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID) -> Account:
        # Không dùng AccountService.get_account_by_id: hàm đó cần current_user và báo lỗi 404 với thông báo khác
        account = await db.scalar(
            select(Account)
            .where(Account.id == account_id, Account.store_id == store_id)
            .with_for_update()
            .execution_options(populate_existing=True)
        )
        if account is None:
            raise not_found("Không tìm thấy tài khoản chi.")
        return account

    # ==========================================
    # CHỐNG GỬI TRÙNG
    # ==========================================
    @staticmethod
    async def _find_replay(
        db: AsyncSession, store_id: uuid.UUID, receipt_id: uuid.UUID, request_hash: str
    ) -> Optional[uuid.UUID]:
        row = (
            await db.execute(
                select(ImportReceipt.store_id, ImportReceipt.request_hash).where(ImportReceipt.id == receipt_id)
            )
        ).first()
        if row is None:
            return None
        if row.store_id != store_id or row.request_hash != request_hash:
            raise AppError(
                "DUPLICATE_REQUEST",
                "Mã chứng từ này đã được dùng với nội dung khác.",
                status.HTTP_409_CONFLICT,
                {"id": str(receipt_id)},
            )
        return receipt_id

    # ==========================================
    # LẬP PHIẾU NHẬP
    # ==========================================
    @staticmethod
    async def create_receipt(
        db: AsyncSession,
        current_user: User,
        payload: ImportReceiptCreate,
    ) -> tuple[ImportReceipt, bool]:
        """
        Lập phiếu nhập trong một giao dịch nguyên tử (plan M3 mục 4.1–4.6).
        Trả về (phiếu, created): created = False khi là request gửi lại cùng nội dung.
        """
        # Giữ giá trị thuần: sau rollback mọi đối tượng ORM (kể cả current_user) bị expire
        store_id = current_user.store_id
        user_id = current_user.id
        request_hash = compute_request_hash(payload)

        replay_id = await ImportReceiptService._find_replay(db, store_id, payload.id, request_hash)
        if replay_id is None:
            try:
                await ImportReceiptService._create(db, store_id, user_id, payload, request_hash)
                return await ImportReceiptService._get_receipt_brief(db, store_id, payload.id), True
            except IntegrityError as exc:
                await db.rollback()
                if not _is_unique_violation(exc):
                    raise
                # Hai request cùng id tới đồng thời: request sau đọc lại phiếu của request trước
                replay_id = await ImportReceiptService._find_replay(db, store_id, payload.id, request_hash)
                if replay_id is None:
                    raise AppError(
                        "STATE_CONFLICT",
                        "Dữ liệu vừa được thay đổi bởi thao tác khác, vui lòng gửi lại phiếu.",
                        status.HTTP_409_CONFLICT,
                    )

        return await ImportReceiptService._get_receipt_brief(db, store_id, replay_id), False

    @staticmethod
    async def _create(
        db: AsyncSession,
        store_id: uuid.UUID,
        user_id: uuid.UUID,
        payload: ImportReceiptCreate,
        request_hash: str,
    ) -> None:
        now = utcnow()
        import_time = payload.import_time.astimezone(timezone.utc) if payload.import_time else now
        if import_time > now + IMPORT_TIME_CLOCK_SKEW or import_time < now - IMPORT_TIME_MAX_BACKDATE:
            raise AppError(
                "IMPORT_TIME_INVALID",
                "Thời điểm nhập không được ở tương lai hoặc trước quá 30 ngày.",
                422,
                {"import_time": import_time.isoformat()},
            )

        # 1. Nhà cung cấp
        supplier = await SupplierService.get_supplier(db, store_id, payload.supplier_id, for_update=True)
        if supplier.status != SupplierStatus.ACTIVE.value:
            raise AppError(
                "SUPPLIER_INACTIVE",
                "Nhà cung cấp đang ngừng hợp tác.",
                422,
                {"supplier_id": supplier.id},
            )

        # 2. Dòng hàng
        products = await ImportReceiptService._lock_products(db, store_id, (l.product_id for l in payload.lines))
        today_vn = now.astimezone(VN_TZ).date()
        batch_expiry: dict[tuple[uuid.UUID, str], date] = {}
        for line_no, line in enumerate(payload.lines, start=1):
            product = products.get(line.product_id)
            if product is None or product.is_deleted or product.product_type != ProductType.GOODS.value:
                raise AppError(
                    "IMPORT_LINE_INVALID_PRODUCT",
                    "Sản phẩm trong phiếu nhập không hợp lệ (không tồn tại, đã xóa hoặc không phải hàng hóa).",
                    422,
                    {"line_no": line_no, "product_id": str(line.product_id)},
                )
            if product.track_expiry:
                if not line.batch_code or line.expiry_date is None or line.expiry_date < today_vn:
                    raise AppError(
                        "IMPORT_BATCH_REQUIRED",
                        "Sản phẩm có hạn dùng phải nhập số lô và hạn dùng hợp lệ.",
                        422,
                        {"line_no": line_no, "product_id": str(product.id)},
                    )
                key = (product.id, line.batch_code)
                if batch_expiry.setdefault(key, line.expiry_date) != line.expiry_date:
                    raise AppError(
                        "IMPORT_BATCH_EXPIRY_MISMATCH",
                        "Số lô đã tồn tại với hạn dùng khác.",
                        422,
                        {"line_no": line_no, "batch_code": line.batch_code},
                    )

        # Tồn sau nhập phải vừa cột NUMERIC(18,3) của tồn, lô và balance_after
        incoming: dict[uuid.UUID, Decimal] = defaultdict(Decimal)
        for line in payload.lines:
            incoming[line.product_id] += line.quantity
        for product_id, qty in incoming.items():
            product = products[product_id]
            if product.stock_quantity + qty > MAX_STOCK_QUANTITY:
                fields = [{"field": f"lines.{i}.quantity", "message": "stock_limit_exceeded"}
                          for i, l in enumerate(payload.lines) if l.product_id == product_id]
                raise AppError(
                    "VALIDATION_FAILED",
                    f"Tồn kho của sản phẩm {product.name} sau khi nhập vượt quá giới hạn cho phép.",
                    status.HTTP_400_BAD_REQUEST,
                    {
                        "fields": fields,
                        "product_id": str(product_id),
                        "max_quantity": f"{MAX_STOCK_QUANTITY:.3f}",
                    },
                )

        batches = await ImportReceiptService._lock_batches_by_code(db, store_id, batch_expiry.keys())
        for (product_id, batch_code), expiry in batch_expiry.items():
            existing = batches.get((product_id, batch_code))
            if existing is not None and existing.expiry_date != expiry:
                raise AppError(
                    "IMPORT_BATCH_EXPIRY_MISMATCH",
                    "Số lô đã tồn tại với hạn dùng khác.",
                    422,
                    {
                        "product_id": str(product_id),
                        "batch_code": batch_code,
                        "existing_expiry_date": existing.expiry_date.isoformat(),
                    },
                )

        # 3. Tiền (chặn trước khi ghi: vượt cột BIGINT sẽ thành lỗi 500)
        amounts = [round_vnd(line.quantity * line.unit_price) for line in payload.lines]
        for line_no, amount in enumerate(amounts, start=1):
            if amount > MAX_MONEY_VND:
                raise AppError(
                    "VALIDATION_FAILED",
                    "Thành tiền của dòng hàng vượt quá giới hạn cho phép.",
                    status.HTTP_400_BAD_REQUEST,
                    {
                        "fields": [{"field": f"lines.{line_no - 1}.quantity", "message": "amount_limit_exceeded"},
                                   {"field": f"lines.{line_no - 1}.unit_price", "message": "amount_limit_exceeded"}],
                        "line_no": line_no,
                        "max_amount": MAX_MONEY_VND,
                    },
                )
        total_amount = sum(amounts)
        if total_amount > MAX_MONEY_VND:
            raise AppError(
                "VALIDATION_FAILED",
                "Tổng giá trị phiếu nhập vượt quá giới hạn cho phép.",
                status.HTTP_400_BAD_REQUEST,
                {"fields": [{"field": "lines", "message": "amount_limit_exceeded"}],
                 "total_amount": total_amount, "max_amount": MAX_MONEY_VND},
            )
        paid_amount = payload.paid_amount
        if paid_amount > total_amount:
            raise AppError(
                "IMPORT_PAID_EXCEEDS_TOTAL",
                "Số tiền trả ngay không được lớn hơn tổng giá trị phiếu nhập.",
                422,
                {"paid_amount": paid_amount, "total_amount": total_amount},
            )
        debt_amount = total_amount - paid_amount

        account: Optional[Account] = None
        if paid_amount > 0:
            if payload.account_id is None:
                raise AppError("IMPORT_ACCOUNT_REQUIRED", "Cần chọn tài khoản chi khi trả tiền ngay.", 422)
            account = await ImportReceiptService._lock_account(db, store_id, payload.account_id)
            if account.status != AccountStatus.ACTIVE.value:
                raise AppError(
                    "ACCOUNT_INACTIVE",
                    "Tài khoản chi đang ngừng hoạt động hoặc đã đóng.",
                    422,
                    {"account_id": str(account.id), "status": account.status},
                )
            # Kiểm tra ngay tại đây để lỗi số dư vẫn đứng trước lỗi hạn trả nợ
            ensure_balance_sufficient(account, -paid_amount)

        due_date = payload.due_date if debt_amount > 0 else None
        if due_date is not None and due_date < import_time.astimezone(VN_TZ).date():
            raise AppError(
                "VALIDATION_FAILED",
                "Hạn trả nợ không được trước ngày nhập hàng.",
                status.HTTP_400_BAD_REQUEST,
                {"fields": [{"field": "due_date", "message": "before_import_time"}]},
            )

        # 4. Ghi chứng từ (thời điểm ghi sổ lấy sau khi đã khóa dòng, D-M3-06)
        posted_at = utcnow()
        receipt_code = await next_document_code(db, store_id, DOC_TYPE, CODE_PREFIX)
        receipt = ImportReceipt(
            id=payload.id,
            store_id=store_id,
            receipt_code=receipt_code,
            supplier_id=supplier.id,
            created_by=user_id,
            account_id=account.id if account is not None else None,
            import_time=import_time,
            total_amount=total_amount,
            paid_amount=paid_amount,
            debt_amount=debt_amount,
            status=ImportReceiptStatus.COMPLETED.value,
            request_hash=request_hash,
            note=payload.note,
        )
        db.add(receipt)
        await db.flush()  # Trùng id do gửi đồng thời sẽ báo lỗi ở đây

        new_batches = False
        for (product_id, batch_code), expiry in batch_expiry.items():
            if (product_id, batch_code) not in batches:
                batch = InventoryBatch(
                    id=new_uuid7(),
                    store_id=store_id,
                    product_id=product_id,
                    batch_code=batch_code,
                    expiry_date=expiry,
                    quantity=Decimal("0.000"),
                )
                db.add(batch)
                batches[(product_id, batch_code)] = batch
                new_batches = True
        if new_batches:
            await db.flush()

        # 5. Từng dòng theo thứ tự: giá vốn bình quân di động (BR-PRD-06), tồn, lô, sổ kho
        for line_no, (line, amount) in enumerate(zip(payload.lines, amounts), start=1):
            product = products[line.product_id]
            batch = batches[(product.id, line.batch_code)] if product.track_expiry else None

            prev_average_cost = product.average_cost
            prev_purchase_price = product.purchase_price
            old_qty = product.stock_quantity
            if old_qty <= 0:
                new_cost = line.unit_price
            else:
                new_cost = round_vnd((old_qty * prev_average_cost + amount) / (old_qty + line.quantity))

            post_stock_movement(
                db,
                product=product,
                quantity=line.quantity,
                movement_type=StockMovementType.IMPORT_IN.value,
                unit_cost=line.unit_price,
                ref_type=REF_TYPE,
                ref_id=receipt.id,
                created_by=user_id,
                batch=batch,
                # Mỗi dòng một mốc tăng dần để balance_after có thứ tự rõ ràng (I-01)
                occurred_at=posted_at + timedelta(microseconds=line_no),
            )
            product.average_cost = new_cost
            product.purchase_price = line.unit_price

            db.add(ImportReceiptDetail(
                id=new_uuid7(),
                import_receipt_id=receipt.id,
                line_no=line_no,
                product_id=product.id,
                batch_id=batch.id if batch is not None else None,
                batch_code=line.batch_code if batch is not None else None,
                expiry_date=line.expiry_date if batch is not None else None,
                quantity=line.quantity,
                unit_price=line.unit_price,
                amount=amount,
                prev_average_cost=prev_average_cost,
                prev_purchase_price=prev_purchase_price,
            ))

        # 6. Trả ngay
        if account is not None:
            await post_transaction(
                db,
                account,
                signed_amount=-paid_amount,
                txn_type=AccountTxnType.IMPORT_PAYMENT.value,
                ref_type=REF_TYPE,
                ref_id=receipt.id,
                created_by=user_id,
                note=f"Trả tiền phiếu nhập {receipt_code}",
                occurred_at=posted_at,
            )

        # 7. Ghi nợ phần còn lại: đúng một khoản nợ cho phiếu (BR-PUR-02)
        if debt_amount > 0:
            db.add(SupplierDebt(
                id=new_uuid7(),
                store_id=store_id,
                supplier_id=supplier.id,
                import_receipt_id=receipt.id,
                total_amount=debt_amount,
                paid_amount=0,
                remain_amount=debt_amount,
                due_date=due_date,
                status=SupplierDebtStatus.UNPAID.value,
            ))
            supplier.current_debt += debt_amount
            supplier.updated_at = posted_at

        audit(db, store_id=store_id, user_id=user_id, module="IMPORT_RECEIPT", action="CREATE",
              entity="ImportReceipt", entity_id=receipt.id,
              summary=(f"Lập phiếu nhập {receipt_code} ({len(payload.lines)} dòng): tổng {total_amount:,}, "
                       f"trả ngay {paid_amount:,}, còn nợ {debt_amount:,}"))
        await db.commit()

    # ==========================================
    # HỦY PHIẾU NHẬP
    # ==========================================
    @staticmethod
    async def _find_consumed_products(
        db: AsyncSession, store_id: uuid.UUID, receipt_id: uuid.UUID
    ) -> list[uuid.UUID]:
        """
        Cách B (D-M3-03): sản phẩm của phiếu đã có dòng sổ kho xuất (trừ IMPORT_CANCEL_OUT)
        kể từ dòng IMPORT_IN của phiếu.
        """
        imp = aliased(StockMovement)
        rows = await db.execute(
            select(StockMovement.product_id)
            .distinct()
            .join(
                imp,
                and_(
                    imp.product_id == StockMovement.product_id,
                    imp.ref_type == REF_TYPE,
                    imp.ref_id == receipt_id,
                    imp.movement_type == StockMovementType.IMPORT_IN.value,
                ),
            )
            .where(
                StockMovement.store_id == store_id,
                StockMovement.quantity < 0,
                StockMovement.movement_type != StockMovementType.IMPORT_CANCEL_OUT.value,
                StockMovement.occurred_at >= imp.occurred_at,
            )
        )
        return list(rows.scalars().all())

    @staticmethod
    def _own_import_times(receipt_id: uuid.UUID):
        """Mốc ghi sổ IMPORT_IN đầu tiên của phiếu theo từng sản phẩm (cột product_id, own_time)."""
        return (
            select(StockMovement.product_id, func.min(StockMovement.occurred_at).label("own_time"))
            .where(
                StockMovement.ref_type == REF_TYPE,
                StockMovement.ref_id == receipt_id,
                StockMovement.movement_type == StockMovementType.IMPORT_IN.value,
            )
            .group_by(StockMovement.product_id)
        )

    @staticmethod
    async def _products_with_later_import(
        db: AsyncSession, store_id: uuid.UUID, receipt_id: uuid.UUID, product_ids: Iterable[uuid.UUID]
    ) -> set[uuid.UUID]:
        """Các sản phẩm mà sau phiếu này còn phiếu nhập COMPLETED khác (một truy vấn cho cả phiếu)."""
        ids = list(product_ids)
        if not ids:
            return set()
        own = (
            ImportReceiptService._own_import_times(receipt_id)
            .where(StockMovement.product_id.in_(ids))
            .subquery()
        )
        rows = await db.execute(
            select(StockMovement.product_id)
            .distinct()
            .join(own, own.c.product_id == StockMovement.product_id)
            .join(ImportReceipt, ImportReceipt.id == StockMovement.ref_id)
            .where(
                StockMovement.store_id == store_id,
                StockMovement.ref_type == REF_TYPE,
                StockMovement.movement_type == StockMovementType.IMPORT_IN.value,
                StockMovement.ref_id != receipt_id,
                ImportReceipt.status == ImportReceiptStatus.COMPLETED.value,
                StockMovement.occurred_at > own.c.own_time,
            )
        )
        return set(rows.scalars().all())

    @staticmethod
    async def _snapshots_before(
        db: AsyncSession,
        store_id: uuid.UUID,
        receipt_id: uuid.UUID,
        lines_by_product: dict[uuid.UUID, list[ImportReceiptDetail]],
    ) -> dict[uuid.UUID, tuple[int, int]]:
        """
        Giá vốn và giá nhập gần nhất 'như chưa từng có phiếu này' của từng sản phẩm (D-M3-04).
        Ảnh chụp prev_* của phiếu có thể chứa ảnh hưởng của phiếu nhập liền trước đã bị hủy sau đó,
        nên lùi qua các phiếu đã hủy liền trước (theo thứ tự ghi sổ) để lấy ảnh chụp của chúng.
        Phiếu đã hủy trước thời điểm ghi sổ của ảnh chụp đang giữ (ban đầu là phiếu này, sau đó là phiếu
        vừa lùi tới) thì bỏ qua: ảnh hưởng của nó không có trong ảnh chụp đó.
        Giá nhập chỉ lùi tiếp khi giá trị đang giữ đúng là giá của phiếu đã hủy (không có sửa tay xen giữa).
        Số truy vấn không phụ thuộc số sản phẩm.
        """
        if not lines_by_product:
            return {}
        own_query = ImportReceiptService._own_import_times(receipt_id).where(
            StockMovement.product_id.in_(list(lines_by_product))
        )
        # Cùng nguồn giờ utcnow() với cancelled_at (timestamptz)
        own_times = {row.product_id: row.own_time for row in (await db.execute(own_query)).all()}
        own = own_query.subquery()
        posted = func.min(StockMovement.occurred_at)
        earlier = await db.execute(
            select(
                StockMovement.product_id,
                StockMovement.ref_id,
                ImportReceipt.status,
                ImportReceipt.cancelled_at,
                posted.label("posted"),
            )
            .join(own, own.c.product_id == StockMovement.product_id)
            .join(ImportReceipt, ImportReceipt.id == StockMovement.ref_id)
            .where(
                StockMovement.store_id == store_id,
                StockMovement.ref_type == REF_TYPE,
                StockMovement.movement_type == StockMovementType.IMPORT_IN.value,
                StockMovement.ref_id != receipt_id,
                StockMovement.occurred_at < own.c.own_time,
            )
            .group_by(StockMovement.product_id, StockMovement.ref_id, ImportReceipt.status, ImportReceipt.cancelled_at)
            .order_by(StockMovement.product_id, posted.desc())
        )
        earlier_by_product: dict[uuid.UUID, list] = defaultdict(list)
        for row in earlier.all():
            earlier_by_product[row.product_id].append(row)

        # Chuỗi phiếu đã hủy liền trước của từng sản phẩm, dừng ở phiếu COMPLETED đầu tiên
        chains: dict[uuid.UUID, list[uuid.UUID]] = {}
        for product_id in lines_by_product:
            chain = []
            ref_time = own_times.get(product_id)  # thời điểm ghi sổ của ảnh chụp đang giữ
            for row in earlier_by_product[product_id]:
                if row.status != ImportReceiptStatus.CANCELLED.value:
                    break
                if row.cancelled_at is not None and row.cancelled_at <= ref_time:
                    continue
                chain.append(row.ref_id)
                ref_time = row.posted
            chains[product_id] = chain

        earlier_lines: dict[tuple[uuid.UUID, uuid.UUID], list[ImportReceiptDetail]] = defaultdict(list)
        pairs = [(earlier_id, product_id) for product_id, chain in chains.items() for earlier_id in chain]
        if pairs:
            rows = await db.execute(
                select(ImportReceiptDetail)
                .where(tuple_(ImportReceiptDetail.import_receipt_id, ImportReceiptDetail.product_id).in_(pairs))
                .order_by(ImportReceiptDetail.line_no)
            )
            for d in rows.scalars().all():
                earlier_lines[(d.import_receipt_id, d.product_id)].append(d)

        snapshots: dict[uuid.UUID, tuple[int, int]] = {}
        for product_id, own_lines in lines_by_product.items():
            average_cost = own_lines[0].prev_average_cost
            purchase_price = own_lines[0].prev_purchase_price
            follow_purchase_price = True
            for earlier_id in chains[product_id]:
                lines = earlier_lines[(earlier_id, product_id)]
                average_cost = lines[0].prev_average_cost
                if follow_purchase_price and purchase_price == lines[-1].unit_price:
                    purchase_price = lines[0].prev_purchase_price
                else:
                    follow_purchase_price = False
            snapshots[product_id] = (average_cost, purchase_price)
        return snapshots

    @staticmethod
    async def cancel_receipt(
        db: AsyncSession,
        current_user: User,
        receipt_id: uuid.UUID,
        reason: str,
    ) -> ImportReceipt:
        """
        Hủy phiếu nhập (BR-PUR-04, M3-R6): đảo tồn, lô, giá vốn, giá nhập, tiền trả ngay và khoản nợ
        bằng các dòng đối ứng (plan M3 mục 4.7).
        """
        store_id = current_user.store_id
        user_id = current_user.id

        receipt = await db.scalar(
            select(ImportReceipt)
            .where(ImportReceipt.id == receipt_id, ImportReceipt.store_id == store_id)
            .with_for_update()
            .execution_options(populate_existing=True)
        )
        if receipt is None:
            raise not_found("Không tìm thấy phiếu nhập.")
        if receipt.status != ImportReceiptStatus.COMPLETED.value:
            raise AppError(
                "STATE_CONFLICT",
                "Phiếu nhập đã bị hủy trước đó.",
                status.HTTP_409_CONFLICT,
                {"status": receipt.status},
            )

        # Khóa dòng theo đúng thứ tự như khi lập phiếu
        supplier = await db.scalar(
            select(Supplier)
            .where(Supplier.id == receipt.supplier_id, Supplier.store_id == store_id)
            .with_for_update()
            .execution_options(populate_existing=True)
        )
        details = list(
            (
                await db.execute(
                    select(ImportReceiptDetail)
                    .where(ImportReceiptDetail.import_receipt_id == receipt.id)
                    .order_by(ImportReceiptDetail.line_no)
                )
            ).scalars().all()
        )
        products = await ImportReceiptService._lock_products(db, store_id, (d.product_id for d in details))
        batches = await ImportReceiptService._lock_batches_by_id(
            db, store_id, (d.batch_id for d in details if d.batch_id is not None)
        )
        account: Optional[Account] = None
        if receipt.paid_amount > 0 and receipt.account_id is not None:
            account = await ImportReceiptService._lock_account(db, store_id, receipt.account_id)
        debt = await db.scalar(
            select(SupplierDebt)
            .where(SupplierDebt.import_receipt_id == receipt.id)
            .with_for_update()
            .execution_options(populate_existing=True)
        )

        # Điều kiện hủy
        if debt is not None and debt.paid_amount > 0:
            raise AppError(
                "IMPORT_CANNOT_CANCEL",
                "Không thể hủy phiếu nhập: khoản nợ của phiếu đã được trả một phần.",
                422,
                {"reason": "DEBT_PAID", "debt_paid_amount": debt.paid_amount},
            )
        consumed = await ImportReceiptService._find_consumed_products(db, store_id, receipt.id)
        if consumed:
            raise AppError(
                "IMPORT_CANNOT_CANCEL",
                "Không thể hủy phiếu nhập: hàng của phiếu đã được bán hoặc xuất kho.",
                422,
                {"reason": "STOCK_CONSUMED", "product_ids": sorted(str(p) for p in consumed)},
            )
        if account is not None and account.status == AccountStatus.CLOSED.value:
            raise AppError(
                "IMPORT_CANNOT_CANCEL",
                "Không thể hủy phiếu nhập: tài khoản đã trả tiền cho phiếu đã bị đóng.",
                422,
                {"reason": "ACCOUNT_CLOSED", "account_id": str(account.id)},
            )

        posted_at = utcnow()
        movement_seq = 0
        lines_by_product: dict[uuid.UUID, list[ImportReceiptDetail]] = defaultdict(list)
        for d in details:
            lines_by_product[d.product_id].append(d)

        # Đọc trước mọi thứ cần để đảo (đang giữ khóa dòng), số truy vấn không phụ thuộc số sản phẩm.
        # Khôi phục giá nhập chỉ khi giá hiện tại đúng là giá phiếu này để lại (dòng cuối của sản phẩm)
        # và không còn phiếu nhập sau hiệu lực; đã sửa tay sau phiếu thì giữ nguyên (M2-R5)
        price_unchanged = [
            pid for pid, lines in lines_by_product.items() if products[pid].purchase_price == lines[-1].unit_price
        ]
        later = await ImportReceiptService._products_with_later_import(db, store_id, receipt.id, price_unchanged)
        restore_purchase_price = {pid for pid in price_unchanged if pid not in later}
        qty_in = {pid: sum((d.quantity for d in lines), Decimal("0")) for pid, lines in lines_by_product.items()}
        # Ảnh chụp chỉ cần khi tồn về 0 (lấy lại giá vốn) hoặc khi khôi phục giá nhập
        snapshots = await ImportReceiptService._snapshots_before(
            db,
            store_id,
            receipt.id,
            {
                pid: lines
                for pid, lines in lines_by_product.items()
                if products[pid].stock_quantity - qty_in[pid] <= 0 or pid in restore_purchase_price
            },
        )

        for product_id in sorted(lines_by_product, key=str):
            product = products[product_id]
            lines = lines_by_product[product_id]
            value_in = sum(d.amount for d in lines)
            qty_now = product.stock_quantity
            cost_now = product.average_cost

            for d in lines:
                movement_seq += 1
                post_stock_movement(
                    db,
                    product=product,
                    quantity=-d.quantity,
                    movement_type=StockMovementType.IMPORT_CANCEL_OUT.value,
                    unit_cost=d.unit_price,
                    ref_type=REF_TYPE,
                    ref_id=receipt.id,
                    created_by=user_id,
                    batch=batches.get(d.batch_id) if d.batch_id is not None else None,
                    occurred_at=posted_at + timedelta(microseconds=movement_seq),
                )

            # Đảo giá vốn (D-M3-04): chính xác vì cách B bảo đảm không có xuất kho xen giữa
            qty_after = qty_now - qty_in[product_id]
            if qty_after > 0:
                product.average_cost = max(0, round_vnd((qty_now * cost_now - value_in) / qty_after))
            else:
                product.average_cost = snapshots[product_id][0]
            if product_id in restore_purchase_price:
                product.purchase_price = snapshots[product_id][1]

        if account is not None:
            await post_transaction(
                db,
                account,
                signed_amount=receipt.paid_amount,
                txn_type=AccountTxnType.IMPORT_CANCEL_REFUND.value,
                ref_type=REF_TYPE,
                ref_id=receipt.id,
                created_by=user_id,
                note=f"Hoàn tiền do hủy phiếu nhập {receipt.receipt_code}",
                occurred_at=posted_at,
            )

        cancelled_debt = 0
        if debt is not None:
            cancelled_debt = debt.remain_amount
            debt.status = SupplierDebtStatus.CANCELLED.value
            debt.updated_at = posted_at
            supplier.current_debt -= debt.remain_amount
            supplier.updated_at = posted_at

        receipt.status = ImportReceiptStatus.CANCELLED.value
        receipt.cancelled_at = posted_at
        receipt.cancelled_by = user_id
        receipt.cancel_reason = reason
        receipt.updated_at = posted_at

        audit(db, store_id=store_id, user_id=user_id, module="IMPORT_RECEIPT", action="CANCEL",
              entity="ImportReceipt", entity_id=receipt.id,
              summary=(f"Hủy phiếu nhập {receipt.receipt_code}. Lý do: {reason}. "
                       f"Hoàn tiền {receipt.paid_amount:,}, hủy nợ {cancelled_debt:,}"))
        await db.commit()
        return await ImportReceiptService._get_receipt_brief(db, store_id, receipt.id)

    # ==========================================
    # TRA CỨU
    # ==========================================
    @staticmethod
    async def get_receipt(db: AsyncSession, store_id: uuid.UUID, receipt_id: uuid.UUID) -> ImportReceipt:
        receipt = await db.scalar(
            select(ImportReceipt)
            .options(
                selectinload(ImportReceipt.supplier),
                selectinload(ImportReceipt.debt),
                selectinload(ImportReceipt.details).selectinload(ImportReceiptDetail.product),
            )
            .where(ImportReceipt.id == receipt_id, ImportReceipt.store_id == store_id)
            .execution_options(populate_existing=True)
        )
        if receipt is None:
            raise not_found("Không tìm thấy phiếu nhập.")
        return receipt

    @staticmethod
    async def _get_receipt_brief(db: AsyncSession, store_id: uuid.UUID, receipt_id: uuid.UUID) -> ImportReceipt:
        """Nạp lại phiếu sau khi lập/hủy: chỉ NCC và khoản nợ mà to_response cần, không nạp dòng hàng."""
        receipt = await db.scalar(
            select(ImportReceipt)
            .options(joinedload(ImportReceipt.supplier), joinedload(ImportReceipt.debt))
            .where(ImportReceipt.id == receipt_id, ImportReceipt.store_id == store_id)
            .execution_options(populate_existing=True)
        )
        if receipt is None:
            raise not_found("Không tìm thấy phiếu nhập.")
        return receipt

    @staticmethod
    async def list_receipts(
        db: AsyncSession,
        current_user: User,
        supplier_id: Optional[int] = None,
        status_filter: Optional[str] = None,
        from_date: Optional[date] = None,
        to_date: Optional[date] = None,
        q: Optional[str] = None,
        limit: int = 50,
        offset: int = 0,
    ) -> tuple[list[ImportReceipt], int]:
        filters = [ImportReceipt.store_id == current_user.store_id]
        if supplier_id is not None:
            filters.append(ImportReceipt.supplier_id == supplier_id)
        if status_filter:
            filters.append(ImportReceipt.status == status_filter.upper())
        if from_date:
            filters.append(ImportReceipt.import_time >= datetime.combine(from_date, time.min, VN_TZ))
        if to_date:
            filters.append(ImportReceipt.import_time < datetime.combine(to_date + timedelta(days=1), time.min, VN_TZ))
        if q and q.strip():
            filters.append(ImportReceipt.receipt_code.ilike(f"%{q.strip()}%"))

        total = await db.scalar(select(func.count(ImportReceipt.id)).where(*filters)) or 0
        rows = await db.execute(
            select(ImportReceipt)
            .options(selectinload(ImportReceipt.supplier), selectinload(ImportReceipt.debt))
            .where(*filters)
            .order_by(ImportReceipt.import_time.desc(), ImportReceipt.created_at.desc())
            .limit(limit)
            .offset(offset)
        )
        return list(rows.scalars().all()), total

    # ==========================================
    # RESPONSE BUILDERS
    # ==========================================
    @staticmethod
    def to_response(receipt: ImportReceipt) -> ImportReceiptResponse:
        return ImportReceiptResponse(**ImportReceiptService._base_fields(receipt))

    @staticmethod
    def to_detail_response(receipt: ImportReceipt) -> ImportReceiptDetailResponse:
        debt = receipt.debt
        return ImportReceiptDetailResponse(
            **ImportReceiptService._base_fields(receipt),
            lines=[
                ImportReceiptLineResponse(
                    line_no=d.line_no,
                    product_id=d.product_id,
                    product_name=d.product.name,
                    sku=d.product.sku,
                    unit=d.product.unit,
                    quantity=d.quantity,
                    unit_price=d.unit_price,
                    amount=d.amount,
                    batch_id=d.batch_id,
                    batch_code=d.batch_code,
                    expiry_date=d.expiry_date,
                )
                for d in receipt.details
            ],
            debt=ImportReceiptDebtResponse(
                id=debt.id,
                total_amount=debt.total_amount,
                paid_amount=debt.paid_amount,
                remain_amount=debt.remain_amount,
                due_date=debt.due_date,
                status=debt.status,
            ) if debt is not None else None,
        )

    @staticmethod
    def _base_fields(receipt: ImportReceipt) -> dict:
        return {
            "id": receipt.id,
            "receipt_code": receipt.receipt_code,
            "supplier": SupplierBrief(id=receipt.supplier.id, name=receipt.supplier.name),
            "import_time": receipt.import_time,
            "total_amount": receipt.total_amount,
            "paid_amount": receipt.paid_amount,
            "debt_amount": receipt.debt_amount,
            "account_id": receipt.account_id,
            "supplier_debt_id": receipt.debt.id if receipt.debt is not None else None,
            "status": receipt.status,
            "note": receipt.note,
            "created_by": receipt.created_by,
            "created_at": receipt.created_at,
            "cancelled_at": receipt.cancelled_at,
            "cancelled_by": receipt.cancelled_by,
            "cancel_reason": receipt.cancel_reason,
        }

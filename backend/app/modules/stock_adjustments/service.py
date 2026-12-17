"""Nghiệp vụ kiểm kê M8: phiếu nháp → duyệt / hủy; chênh lệch tính tại thời điểm đếm (D13, BR-STK-03).

Duyệt chỉ ghi bút toán chênh lệch (`ADJUST_IN` / `ADJUST_OUT`) vào sổ kho, không ghi đè `stock_quantity`,
nên hàng bán trong lúc đếm không bị mất (I-01, I-02).
"""
from __future__ import annotations

import hashlib
import json
import uuid
from datetime import date, datetime, timedelta
from decimal import Decimal
from typing import Optional

from sqlalchemy import func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.errors import AppError, is_unique_violation, not_found
from app.db.enum import AdjustmentStatus, AdjustmentType, ProductType, StockMovementType
from app.db.models.product import InventoryBatch, Product, StockAdjustment, StockAdjustmentDetail, StockMovement
from app.modules.pos.actor import Actor
from app.modules.pos.repository import vn_day_start_utc
from app.modules.pos.stock import lock_batches_by_id, lock_products
from app.modules.stock_adjustments.schemas import (
    CancelAdjustmentRequest, CountLineInput, CreateAdjustmentRequest, NewBatchInput, UpdateAdjustmentRequest,
)
from app.modules.notifications.service import notify
from app.services.audit import audit
from app.services.ledger import next_document_code, post_stock_movement, utcnow
from app.services.subscription import ensure_writable

AUDIT_MODULE = "STOCK_ADJUSTMENT"
REF_TYPE = "STOCK_ADJUSTMENT"
CODE_DOC_TYPE = "STOCK_ADJUSTMENT"
CODE_PREFIX = "KK"
FUTURE_TOLERANCE = timedelta(minutes=2)  # lệch đồng hồ máy khách


def compute_request_hash(payload: CreateAdjustmentRequest) -> str:
    canonical = json.dumps(payload.model_dump(mode="json"), sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def _validation(field: str, message: str) -> AppError:
    return AppError("VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ", 400,
                    {"fields": [{"field": field, "message": message}]})


async def load_adjustment(
    db: AsyncSession, store_id: uuid.UUID, adjustment_id: uuid.UUID, *, for_update: bool = False
) -> Optional[StockAdjustment]:
    stmt = (
        select(StockAdjustment)
        .options(selectinload(StockAdjustment.details).selectinload(StockAdjustmentDetail.product),
                 selectinload(StockAdjustment.creator))
        .where(StockAdjustment.id == adjustment_id, StockAdjustment.store_id == store_id)
        .execution_options(populate_existing=True)
    )
    if for_update:
        stmt = stmt.with_for_update(of=StockAdjustment)
    return (await db.execute(stmt)).scalar_one_or_none()


async def batch_codes_of(db: AsyncSession, adjustment: StockAdjustment) -> dict[uuid.UUID, str]:
    ids = {d.batch_id for d in adjustment.details if d.batch_id}
    if not ids:
        return {}
    rows = (await db.execute(select(InventoryBatch.id, InventoryBatch.batch_code).where(InventoryBatch.id.in_(ids)))).all()
    return {r[0]: r[1] for r in rows}


async def _system_quantity(
    db: AsyncSession, store_id: uuid.UUID, product_id: uuid.UUID, batch_id: Optional[uuid.UUID], at: datetime,
) -> Decimal:
    """Tồn trong sổ kho của sản phẩm (hoặc lô) tại thời điểm `at` (BR-STK-03)."""
    conditions = [StockMovement.store_id == store_id, StockMovement.product_id == product_id,
                  StockMovement.occurred_at <= at]
    if batch_id is not None:
        conditions.append(StockMovement.batch_id == batch_id)
    value = (await db.execute(select(func.coalesce(func.sum(StockMovement.quantity), 0)).where(*conditions))).scalar_one()
    return Decimal(value).quantize(Decimal("0.001"))


async def _has_movement(db: AsyncSession, store_id: uuid.UUID, product_id: uuid.UUID) -> bool:
    return (await db.execute(
        select(StockMovement.id).where(StockMovement.store_id == store_id, StockMovement.product_id == product_id).limit(1)
    )).first() is not None


async def _ensure_new_batch(
    db: AsyncSession, store_id: uuid.UUID, product: Product, spec: NewBatchInput, field: str,
) -> InventoryBatch:
    """Lô khai báo trên dòng tồn đầu kỳ: tạo lô rỗng (số lượng 0), duyệt phiếu mới ghi số lượng vào sổ kho.

    Lô rỗng cùng mã còn sót từ phiếu nháp đã hủy được dùng lại (cập nhật hạn dùng); lô đã có hàng thì báo lỗi.
    Lô rỗng không hiện ở danh sách lô còn hàng và không bị FEFO chọn (quantity > 0).
    """
    existing = (await db.execute(
        select(InventoryBatch).where(
            InventoryBatch.store_id == store_id, InventoryBatch.product_id == product.id,
            InventoryBatch.batch_code == spec.batch_code,
        ).with_for_update()
    )).scalar_one_or_none()
    if existing is None:
        batch = InventoryBatch(
            store_id=store_id, product_id=product.id, batch_code=spec.batch_code, expiry_date=spec.expiry_date,
            manufacturing_date=spec.manufacturing_date, quantity=Decimal("0.000"),
        )
        db.add(batch)
        await db.flush()
        return batch
    has_movement = (await db.execute(
        select(StockMovement.id).where(StockMovement.store_id == store_id, StockMovement.batch_id == existing.id).limit(1)
    )).first() is not None
    if has_movement or existing.quantity != 0:
        raise AppError("ADJUSTMENT_BATCH_EXISTS", f"Lô {spec.batch_code} của sản phẩm {product.name} đã tồn tại.", 422,
                       {"product_id": str(product.id), "field": field})
    existing.expiry_date = spec.expiry_date
    existing.manufacturing_date = spec.manufacturing_date
    return existing


def _ensure_trackable(product: Product, field: str) -> None:
    if product.product_type != ProductType.GOODS.value or not product.is_inventory_tracked:
        raise AppError("ADJUSTMENT_PRODUCT_NOT_TRACKED",
                       f"Sản phẩm {product.name} là dịch vụ/combo hoặc không theo dõi tồn, không kiểm kê được.", 422,
                       {"product_id": str(product.id), "field": field})


async def _build_lines(
    db: AsyncSession, store_id: uuid.UUID, adjustment_type: str, lines: list[CountLineInput], now: datetime,
) -> list[tuple[CountLineInput, Product, Optional[InventoryBatch], datetime, Decimal]]:
    """Kiểm tra từng dòng và tính tồn hệ thống tại thời điểm đếm."""
    product_ids = {line.product_id for line in lines}
    products = {p.id: p for p in (await db.execute(
        select(Product).where(Product.store_id == store_id, Product.id.in_(product_ids), Product.is_deleted.is_(False))
    )).scalars().all()}
    batch_ids = {line.batch_id for line in lines if line.batch_id}
    batches = {}
    if batch_ids:
        batches = {b.id: b for b in (await db.execute(
            select(InventoryBatch).where(InventoryBatch.store_id == store_id, InventoryBatch.id.in_(batch_ids))
        )).scalars().all()}

    result = []
    for idx, line in enumerate(lines):
        product = products.get(line.product_id)
        if product is None:
            raise not_found("Không tìm thấy sản phẩm.")
        _ensure_trackable(product, f"lines.{idx}.product_id")
        batch = None
        if line.new_batch is not None:
            if adjustment_type != AdjustmentType.OPENING_BALANCE.value:
                raise _validation(f"lines.{idx}.new_batch", "Chỉ tạo lô mới trong phiếu tồn đầu kỳ.")
            if not product.track_expiry:
                raise _validation(f"lines.{idx}.new_batch", "Sản phẩm không theo dõi hạn dùng, không tạo lô.")
            batch = await _ensure_new_batch(db, store_id, product, line.new_batch, f"lines.{idx}.new_batch")
        elif product.track_expiry:
            if line.batch_id is None:
                raise _validation(f"lines.{idx}.batch_id", "Sản phẩm theo dõi hạn dùng phải kiểm kê theo lô.")
            batch = batches.get(line.batch_id)
            if batch is None or batch.product_id != product.id:
                raise _validation(f"lines.{idx}.batch_id", "Lô không thuộc sản phẩm này.")
        elif line.batch_id is not None:
            raise _validation(f"lines.{idx}.batch_id", "Sản phẩm không theo dõi hạn dùng, không chọn lô.")
        counted_at = line.counted_at or now
        if counted_at > now + FUTURE_TOLERANCE:
            raise _validation(f"lines.{idx}.counted_at", "Thời điểm đếm không được ở tương lai.")
        if adjustment_type == AdjustmentType.OPENING_BALANCE.value:
            if await _has_movement(db, store_id, product.id):
                raise AppError("ADJUSTMENT_OPENING_BALANCE_NOT_ALLOWED",
                               f"Sản phẩm {product.name} đã có biến động kho, không nhập tồn đầu kỳ được.", 422,
                               {"product_id": str(product.id)})
            system_qty = Decimal("0.000")
        else:
            system_qty = await _system_quantity(db, store_id, product.id, batch.id if batch else None, counted_at)
        result.append((line, product, batch, counted_at, system_qty))
    return result


def _detail_of(adjustment_id: uuid.UUID, line_no: int, built) -> StockAdjustmentDetail:
    line, product, batch, counted_at, system_qty = built
    return StockAdjustmentDetail(
        adjustment_id=adjustment_id, line_no=line_no, product_id=product.id, batch_id=batch.id if batch else None,
        counted_at=counted_at, system_quantity=system_qty, actual_quantity=line.actual_quantity,
        diff_quantity=line.actual_quantity - system_qty, unit_cost=product.average_cost,
    )


class AdjustmentService:
    # ------------------------------------------------------------------ tạo
    @staticmethod
    async def create(db: AsyncSession, actor: Actor, payload: CreateAdjustmentRequest) -> tuple[StockAdjustment, bool]:
        request_hash = compute_request_hash(payload)
        if not await AdjustmentService._find_replay(db, actor.store_id, payload.id, request_hash):
            try:
                if await AdjustmentService._create(db, actor, payload, request_hash):
                    return await AdjustmentService._load(db, actor.store_id, payload.id), True
            except IntegrityError as exc:
                await db.rollback()
                if not is_unique_violation(exc):
                    raise
                if not await AdjustmentService._find_replay(db, actor.store_id, payload.id, request_hash):
                    raise AppError("STATE_CONFLICT",
                                   "Dữ liệu vừa được thay đổi bởi thao tác khác, vui lòng gửi lại phiếu kiểm kê.", 409)
        return await AdjustmentService._load(db, actor.store_id, payload.id), False

    @staticmethod
    async def _load(db: AsyncSession, store_id: uuid.UUID, adjustment_id: uuid.UUID) -> StockAdjustment:
        adjustment = await load_adjustment(db, store_id, adjustment_id)
        if adjustment is None:
            raise not_found("Không tìm thấy phiếu kiểm kê.")
        return adjustment

    @staticmethod
    async def _find_replay(db: AsyncSession, store_id: uuid.UUID, adjustment_id: uuid.UUID, request_hash: str) -> bool:
        row = (await db.execute(
            select(StockAdjustment.store_id, StockAdjustment.request_hash).where(StockAdjustment.id == adjustment_id)
        )).first()
        if row is None:
            return False
        if row.store_id != store_id or row.request_hash != request_hash:
            raise AppError("DUPLICATE_REQUEST", "Mã phiếu kiểm kê này đã được dùng với nội dung khác.", 409,
                           {"id": str(adjustment_id)})
        return True

    @staticmethod
    async def _create(db: AsyncSession, actor: Actor, payload: CreateAdjustmentRequest, request_hash: str) -> bool:
        await ensure_writable(db, actor.store_id)
        now = utcnow()
        built = await _build_lines(db, actor.store_id, payload.adjustment_type.value, payload.lines, now)
        code = await next_document_code(db, actor.store_id, CODE_DOC_TYPE, CODE_PREFIX)
        if await AdjustmentService._find_replay(db, actor.store_id, payload.id, request_hash):
            await db.rollback()
            return False
        adjustment = StockAdjustment(
            id=payload.id, store_id=actor.store_id, adjustment_code=code,
            adjustment_type=payload.adjustment_type.value, created_by=actor.user_id, adjustment_time=now,
            reason=payload.reason, status=AdjustmentStatus.DRAFT.value, request_hash=request_hash,
        )
        adjustment.details = [_detail_of(adjustment.id, no, b) for no, b in enumerate(built, start=1)]
        db.add(adjustment)
        audit(db, store_id=actor.store_id, user_id=actor.user_id, module=AUDIT_MODULE, action="CREATE",
              entity="StockAdjustment", entity_id=adjustment.id,
              summary=f"Lập phiếu kiểm kê {code} ({payload.adjustment_type.value}), {len(built)} dòng")
        await notify(db, store_id=actor.store_id, event_type="STOCK_COUNT_PENDING", entity_type="stock_adjustment",
                     entity_id=adjustment.id, permission="stock.adjust.approve", exclude_user_id=actor.user_id)
        await db.commit()
        return True

    # ------------------------------------------------------------------ sửa nháp
    @staticmethod
    def _ensure_can_edit(actor: Actor, adjustment: StockAdjustment) -> None:
        if adjustment.created_by != actor.user_id and not actor.can("stock.adjust.approve"):
            raise AppError("PERMISSION_DENIED", "Chỉ người lập phiếu hoặc người duyệt mới sửa được phiếu này.", 403)

    @staticmethod
    async def update(db: AsyncSession, actor: Actor, adjustment_id: uuid.UUID,
                     payload: UpdateAdjustmentRequest) -> StockAdjustment:
        await ensure_writable(db, actor.store_id)
        adjustment = await load_adjustment(db, actor.store_id, adjustment_id, for_update=True)
        if adjustment is None:
            raise not_found("Không tìm thấy phiếu kiểm kê.")
        AdjustmentService._ensure_can_edit(actor, adjustment)
        if adjustment.status != AdjustmentStatus.DRAFT.value:
            raise AppError("ADJUSTMENT_NOT_DRAFT", "Chỉ sửa được phiếu kiểm kê nháp.", 409,
                           {"status": adjustment.status})
        now = utcnow()
        remove = {(k.product_id, k.batch_id) for k in payload.remove_lines}
        existing = {(d.product_id, d.batch_id): d for d in adjustment.details}
        unknown = remove - set(existing)
        if unknown:
            raise _validation("remove_lines", "Dòng cần bỏ không có trong phiếu.")
        for key in remove:
            adjustment.details.remove(existing[key])

        built = await _build_lines(db, actor.store_id, adjustment.adjustment_type, payload.lines, now)
        for b in built:
            key = (b[1].id, b[2].id if b[2] else None)
            old = existing.get(key)
            if old is not None and old in adjustment.details:
                adjustment.details.remove(old)
        await db.flush()
        next_no = max([d.line_no for d in adjustment.details], default=0)
        for offset, b in enumerate(built, start=1):
            adjustment.details.append(_detail_of(adjustment.id, next_no + offset, b))
        if not adjustment.details:
            raise _validation("lines", "Phiếu kiểm kê phải còn ít nhất một dòng.")
        if payload.reason is not None:
            adjustment.reason = payload.reason
        audit(db, store_id=actor.store_id, user_id=actor.user_id, module=AUDIT_MODULE, action="UPDATE",
              entity="StockAdjustment", entity_id=adjustment.id,
              summary=f"Sửa phiếu kiểm kê nháp {adjustment.adjustment_code}")
        await db.commit()
        return await AdjustmentService._load(db, actor.store_id, adjustment_id)

    # ------------------------------------------------------------------ duyệt / hủy
    @staticmethod
    async def approve(db: AsyncSession, actor: Actor, adjustment_id: uuid.UUID) -> StockAdjustment:
        await ensure_writable(db, actor.store_id)
        adjustment = await load_adjustment(db, actor.store_id, adjustment_id, for_update=True)
        if adjustment is None:
            raise not_found("Không tìm thấy phiếu kiểm kê.")
        if adjustment.status != AdjustmentStatus.DRAFT.value:
            raise AppError("ADJUSTMENT_NOT_DRAFT", "Phiếu kiểm kê đã được duyệt hoặc đã hủy.", 409,
                           {"status": adjustment.status})
        now = utcnow()
        details = list(adjustment.details)
        products = await lock_products(db, actor.store_id, (d.product_id for d in details))
        batches = await lock_batches_by_id(db, actor.store_id, (d.batch_id for d in details if d.batch_id))
        is_opening = adjustment.adjustment_type == AdjustmentType.OPENING_BALANCE.value

        seq = 0
        for d in details:
            product = products.get(d.product_id)
            if product is None or product.is_deleted:
                raise not_found("Không tìm thấy sản phẩm.")
            _ensure_trackable(product, "product_id")
            if is_opening and await _has_movement(db, actor.store_id, product.id):
                raise AppError("ADJUSTMENT_OPENING_BALANCE_NOT_ALLOWED",
                               f"Sản phẩm {product.name} đã có biến động kho, không nhập tồn đầu kỳ được.", 422,
                               {"product_id": str(product.id)})
            d.unit_cost = product.average_cost  # giá vốn bình quân hiện tại (M8-R9), không đổi giá vốn
            if d.diff_quantity == 0:
                continue
            seq += 1
            post_stock_movement(
                db, product=product, quantity=d.diff_quantity,
                movement_type=(StockMovementType.ADJUST_IN if d.diff_quantity > 0 else StockMovementType.ADJUST_OUT).value,
                unit_cost=product.average_cost, ref_type=REF_TYPE, ref_id=adjustment.id, created_by=actor.user_id,
                batch=batches.get(d.batch_id) if d.batch_id else None, occurred_at=now + timedelta(microseconds=seq),
            )
        adjustment.status = AdjustmentStatus.APPROVED.value
        adjustment.approved_by = actor.user_id
        adjustment.approved_at = now
        audit(db, store_id=actor.store_id, user_id=actor.user_id, module=AUDIT_MODULE, action="APPROVE",
              entity="StockAdjustment", entity_id=adjustment.id,
              summary=f"Duyệt phiếu kiểm kê {adjustment.adjustment_code}: {seq} dòng chênh lệch")
        if adjustment.created_by != actor.user_id:
            await notify(db, store_id=actor.store_id, event_type="STOCK_COUNT_APPROVED", entity_type="stock_adjustment",
                         entity_id=adjustment.id, user_ids=[adjustment.created_by])
        await db.commit()
        return await AdjustmentService._load(db, actor.store_id, adjustment_id)

    @staticmethod
    async def cancel(db: AsyncSession, actor: Actor, adjustment_id: uuid.UUID,
                     payload: Optional[CancelAdjustmentRequest]) -> StockAdjustment:
        await ensure_writable(db, actor.store_id)
        adjustment = await load_adjustment(db, actor.store_id, adjustment_id, for_update=True)
        if adjustment is None:
            raise not_found("Không tìm thấy phiếu kiểm kê.")
        AdjustmentService._ensure_can_edit(actor, adjustment)
        if adjustment.status != AdjustmentStatus.DRAFT.value:
            raise AppError("ADJUSTMENT_NOT_DRAFT", "Chỉ hủy được phiếu kiểm kê nháp.", 409,
                           {"status": adjustment.status})
        adjustment.status = AdjustmentStatus.CANCELLED.value
        adjustment.cancelled_by = actor.user_id
        adjustment.cancelled_at = utcnow()
        adjustment.cancel_reason = payload.reason if payload else None
        audit(db, store_id=actor.store_id, user_id=actor.user_id, module=AUDIT_MODULE, action="CANCEL",
              entity="StockAdjustment", entity_id=adjustment.id,
              summary=f"Hủy phiếu kiểm kê {adjustment.adjustment_code}")
        if adjustment.created_by != actor.user_id:  # an approver cancelled someone else's draft
            await notify(db, store_id=actor.store_id, event_type="STOCK_COUNT_CANCELLED",
                         entity_type="stock_adjustment", entity_id=adjustment.id, user_ids=[adjustment.created_by])
        await db.commit()
        return await AdjustmentService._load(db, actor.store_id, adjustment_id)

    # ------------------------------------------------------------------ đọc
    @staticmethod
    async def get(db: AsyncSession, actor: Actor, adjustment_id: uuid.UUID) -> StockAdjustment:
        return await AdjustmentService._load(db, actor.store_id, adjustment_id)

    @staticmethod
    async def list(
        db: AsyncSession, actor: Actor, *, status: Optional[str], from_date: Optional[date], to_date: Optional[date],
        limit: int, offset: int,
    ) -> tuple[list[tuple[StockAdjustment, int]], int]:
        conditions = [StockAdjustment.store_id == actor.store_id]
        if status is not None:
            conditions.append(StockAdjustment.status == status)
        start = vn_day_start_utc(from_date) if from_date is not None else None
        end = vn_day_start_utc(to_date, days_after=1) if to_date is not None else None
        if start is not None:
            conditions.append(StockAdjustment.adjustment_time >= start)
        if end is not None:
            conditions.append(StockAdjustment.adjustment_time < end)
        total = int((await db.execute(select(func.count(StockAdjustment.id)).where(*conditions))).scalar_one())
        counts = (select(StockAdjustmentDetail.adjustment_id.label("aid"), func.count().label("n"))
                  .group_by(StockAdjustmentDetail.adjustment_id).subquery())
        rows = (await db.execute(
            select(StockAdjustment, func.coalesce(counts.c.n, 0))
            .outerjoin(counts, counts.c.aid == StockAdjustment.id)
            .options(selectinload(StockAdjustment.creator))
            .where(*conditions).order_by(StockAdjustment.adjustment_time.desc(), StockAdjustment.id)
            .limit(limit).offset(offset)
        )).all()
        return [(r[0], int(r[1])) for r in rows], total

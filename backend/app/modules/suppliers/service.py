from __future__ import annotations

import uuid
from typing import Optional
from sqlalchemy import select, func, or_
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.errors import AppError, not_found
from app.core.pagination import build_page
from app.core.search import LIKE_ESCAPE, contains_pattern
from app.db.enum import SupplierStatus, ImportReceiptStatus, SupplierDebtStatus
from app.db.models.debt import SupplierDebt
from app.db.models.inventory import Supplier, ImportReceipt
from app.db.models.user import User
from app.modules.suppliers.schemas import (
    SupplierCreate,
    SupplierUpdate,
    SupplierResponse,
    SupplierDetailResponse,
    SupplierReceiptBrief,
    SupplierDebtBrief,
)
from app.services.audit import audit
from app.services.ledger import utcnow

RECENT_RECEIPTS_LIMIT = 10


def _receipt_brief(receipt: ImportReceipt) -> SupplierReceiptBrief:
    debt = receipt.debt
    return SupplierReceiptBrief(
        id=receipt.id,
        receipt_code=receipt.receipt_code,
        import_time=receipt.import_time,
        total_amount=receipt.total_amount,
        paid_amount=receipt.paid_amount,
        debt_amount=receipt.debt_amount,
        debt_remain_amount=debt.remain_amount if debt is not None and debt.status in ("UNPAID", "PARTIAL") else 0,
        debt_status=debt.status if debt is not None else None,
        status=receipt.status,
    )


class SupplierService:
    @staticmethod
    async def get_supplier(
        db: AsyncSession,
        store_id: uuid.UUID,
        supplier_id: uuid.UUID,
        for_update: bool = False,
    ) -> Supplier:
        """
        Lấy NCC chưa xóa thuộc cửa hàng. Không phân biệt 'không tồn tại' và 'thuộc cửa hàng khác'.
        """
        stmt = select(Supplier).where(
            Supplier.id == supplier_id,
            Supplier.store_id == store_id,
            Supplier.deleted_at.is_(None),
        )
        if for_update:
            stmt = stmt.with_for_update().execution_options(populate_existing=True)
        supplier = await db.scalar(stmt)
        if supplier is None:
            raise not_found("Không tìm thấy nhà cung cấp.")
        return supplier

    @staticmethod
    async def list_suppliers(
        db: AsyncSession,
        current_user: User,
        q: Optional[str] = None,
        status_filter: Optional[str] = None,
        has_debt: Optional[bool] = None,
        limit: int = 50,
        offset: int = 0,
    ) -> dict:
        filters = [
            Supplier.store_id == current_user.store_id,
            Supplier.deleted_at.is_(None),
        ]
        if q and q.strip():
            kw = contains_pattern(q)
            filters.append(or_(Supplier.name.ilike(kw, escape=LIKE_ESCAPE), Supplier.phone.ilike(kw, escape=LIKE_ESCAPE)))
        if status_filter:
            filters.append(Supplier.status == status_filter.upper())
        if has_debt is True:
            filters.append(Supplier.current_debt > 0)
        elif has_debt is False:
            filters.append(Supplier.current_debt == 0)

        total = await db.scalar(select(func.count(Supplier.id)).where(*filters)) or 0
        rows = await db.execute(
            select(Supplier)
            .where(*filters)
            .order_by(Supplier.name.asc(), Supplier.id.asc())
            .limit(limit + 1)
            .offset(offset)
        )
        items = [SupplierResponse.model_validate(s) for s in rows.scalars().all()]
        return build_page(items, limit, offset, total)

    @staticmethod
    async def create_supplier(
        db: AsyncSession,
        current_user: User,
        payload: SupplierCreate,
    ) -> Supplier:
        supplier = Supplier(
            store_id=current_user.store_id,
            name=payload.name,
            phone=payload.phone,
            email=payload.email,
            address=payload.address,
            note=payload.note,
            current_debt=0,
            status=SupplierStatus.ACTIVE.value,
        )
        db.add(supplier)
        await db.flush()

        audit(db, store_id=current_user.store_id, user_id=current_user.id, module="SUPPLIER", action="CREATE",
              entity="Supplier", entity_id=supplier.id, summary=f"Tạo nhà cung cấp '{supplier.name}'")
        await db.commit()
        await db.refresh(supplier)
        return supplier

    @staticmethod
    async def get_detail(
        db: AsyncSession,
        current_user: User,
        supplier_id: uuid.UUID,
    ) -> SupplierDetailResponse:
        supplier = await SupplierService.get_supplier(db, current_user.store_id, supplier_id)

        receipts = await db.execute(
            select(ImportReceipt)
            .options(selectinload(ImportReceipt.debt))
            .where(
                ImportReceipt.store_id == current_user.store_id,
                ImportReceipt.supplier_id == supplier.id,
            )
            .order_by(ImportReceipt.import_time.desc(), ImportReceipt.created_at.desc())
            .limit(RECENT_RECEIPTS_LIMIT)
        )
        debts = await db.execute(
            select(SupplierDebt)
            .where(
                SupplierDebt.store_id == current_user.store_id,
                SupplierDebt.supplier_id == supplier.id,
                SupplierDebt.status.in_([SupplierDebtStatus.UNPAID.value, SupplierDebtStatus.PARTIAL.value]),
            )
            .order_by(SupplierDebt.created_at.asc())
        )

        base = SupplierResponse.model_validate(supplier).model_dump()
        return SupplierDetailResponse(
            **base,
            recent_receipts=[_receipt_brief(r) for r in receipts.scalars().all()],
            open_debts=[SupplierDebtBrief.model_validate(d) for d in debts.scalars().all()],
        )

    @staticmethod
    async def update_supplier(
        db: AsyncSession,
        current_user: User,
        supplier_id: uuid.UUID,
        payload: SupplierUpdate,
    ) -> Supplier:
        supplier = await SupplierService.get_supplier(db, current_user.store_id, supplier_id, for_update=True)
        sent = payload.model_dump(exclude_unset=True)
        # name / status gửi null nghĩa là giữ nguyên; phone / email / address / note gửi null là xóa
        new_values = {f: v for f, v in sent.items() if v is not None or f not in ("name", "status")}
        if "status" in new_values:
            # INACTIVE được phép kể cả khi còn nợ: vẫn trả nợ ở M7, chỉ chặn lập phiếu nhập mới
            new_values["status"] = SupplierStatus(new_values["status"]).value

        old_status = supplier.status
        changed = sorted(f for f, v in new_values.items() if getattr(supplier, f) != v)
        if not changed:
            return supplier
        for field in changed:
            setattr(supplier, field, new_values[field])
        supplier.updated_at = utcnow()

        summary = f"Cập nhật nhà cung cấp '{supplier.name}' (các trường: {', '.join(changed)})"
        if supplier.status != old_status:
            summary += f"; trạng thái {old_status} → {supplier.status}, nợ hiện tại {supplier.current_debt:,}"
        audit(db, store_id=current_user.store_id, user_id=current_user.id, module="SUPPLIER", action="UPDATE",
              entity="Supplier", entity_id=supplier.id, summary=summary)
        await db.commit()
        await db.refresh(supplier)
        return supplier

    @staticmethod
    async def delete_supplier(
        db: AsyncSession,
        current_user: User,
        supplier_id: uuid.UUID,
    ) -> None:
        """
        Xóa mềm: chỉ dành cho NCC tạo nhầm. NCC còn nợ hoặc đã có phiếu nhập hoàn tất
        thì chuyển INACTIVE thay vì xóa (M3-R7, D-M3-01).
        """
        supplier = await SupplierService.get_supplier(db, current_user.store_id, supplier_id, for_update=True)

        if supplier.current_debt > 0:
            raise AppError(
                "SUPPLIER_HAS_DEBT",
                "Không thể xóa nhà cung cấp khi còn công nợ.",
                422,
                {"current_debt": supplier.current_debt},
            )

        completed_receipts = await db.scalar(
            select(func.count(ImportReceipt.id)).where(
                ImportReceipt.store_id == current_user.store_id,
                ImportReceipt.supplier_id == supplier.id,
                ImportReceipt.status == ImportReceiptStatus.COMPLETED.value,
            )
        ) or 0
        if completed_receipts > 0:
            raise AppError(
                "SUPPLIER_HAS_RECEIPTS",
                "Nhà cung cấp đã có phiếu nhập, hãy chuyển sang Ngừng hợp tác thay vì xóa.",
                422,
                {"completed_receipts": completed_receipts},
            )

        supplier.deleted_at = utcnow()
        supplier.updated_at = supplier.deleted_at
        audit(db, store_id=current_user.store_id, user_id=current_user.id, module="SUPPLIER", action="DELETE",
              entity="Supplier", entity_id=supplier.id, summary=f"Xóa mềm nhà cung cấp '{supplier.name}'")
        await db.commit()

"""Hồ sơ thuế theo năm: đọc (kèm trạng thái hóa đơn điện tử tính khi đọc) và ghi (ADR-M11-0001 3.2, 7.4, 8).

`storeId` chỉ lấy từ người dùng. Ghi trong MỘT giao dịch: khóa tư vấn theo cửa hàng, rồi `FOR UPDATE` các dòng hồ sơ
Y-1, Y, Y+1 theo năm tăng dần (Y được tạo bằng `INSERT ... ON CONFLICT DO NOTHING` nếu chưa có), kiểm khóa phương pháp
và xung đột với năm sau, cập nhật, ghi audit, commit.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import date
from decimal import Decimal
from typing import Any, Optional

from sqlalchemy import select, text
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, validation_error
from app.core.ids import new_uuid7
from app.db.models.tax import TaxProfile
from app.db.models.user import User
from app.modules.tax.engine.codes import PitMethod, ProvisionalMode
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import TaxResult
from app.modules.tax.service.codes import MethodSource, TaxErrorCode
from app.modules.tax.service.defaults import (
    DEFAULT_PIT_METHOD, DEFAULT_PIT_REDUCTION_ENABLED, DEFAULT_PROVISIONAL_MODE, DEFAULT_VAT_REDUCTION_ENABLED,
)
from app.modules.tax.service.inputs import TaxContext, check_tax_year, load_context, resolve_prior_revenue
from app.modules.tax.service.method_check import method_conflict_warnings, method_requirement
from app.modules.tax.service.method_policy import LockReason, MethodDecision, conflicts_with_next_year, free_decision
from app.modules.tax.service.obligations import obligation_of
from app.modules.tax.service.scope import effective_required, profit_method_enabled, profit_unsupported, scope_of
from app.modules.tax.service.warnings import warning_view
from app.services.audit import audit

MIN_BUSINESS_START_YEAR = 1900
_AUDITED = ("pit_method", "method_locked_until_year", "method_source", "prior_year_revenue", "business_start_date",
            "location_code", "provisional_mode", "vat_reduction_enabled", "pit_reduction_enabled")


@dataclass(frozen=True, slots=True)
class ProfileChange:
    """Nội dung PUT hồ sơ (thay toàn bộ; trường vắng nhận giá trị mặc định)."""

    pit_method: PitMethod
    prior_year_revenue: Optional[int] = None
    business_start_date: Optional[date] = None
    location_code: Optional[str] = None
    provisional_mode: ProvisionalMode = DEFAULT_PROVISIONAL_MODE
    vat_reduction_enabled: bool = DEFAULT_VAT_REDUCTION_ENABLED
    pit_reduction_enabled: bool = DEFAULT_PIT_REDUCTION_ENABLED


def _json_value(value: Any) -> Any:
    if isinstance(value, Decimal):
        return int(value)
    return value.isoformat() if isinstance(value, date) else value


def _snapshot(row: TaxProfile) -> dict[str, Any]:
    return {name: _json_value(getattr(row, name)) for name in _AUDITED}


def _stored_or_default(row: Optional[TaxProfile], required: Optional[MethodDecision]) -> MethodDecision:
    """Phương pháp hiển thị: hồ sơ đã lưu; chưa có thì phương pháp bắt buộc (nếu có) hoặc mặc định."""
    if row is not None:
        return MethodDecision(PitMethod(row.pit_method), row.method_locked_until_year, MethodSource(row.method_source))
    return effective_required(required) or MethodDecision(DEFAULT_PIT_METHOD, None, MethodSource.CHOSEN)


def _view(
    ctx: TaxContext, result: TaxResult, today: date, required: Optional[MethodDecision],
) -> dict[str, Any]:
    row, obligation = ctx.profile_row, obligation_of(ctx, result, today)
    method = _stored_or_default(row, required)
    prior = ctx.prior.amount
    return {
        "tax_year": ctx.tax_year,
        "exists": row is not None,
        "pit_method": method.method,
        "method_locked_until_year": method.locked_until_year,
        "method_source": method.source,
        "prior_year_revenue": int(row.prior_year_revenue) if row and row.prior_year_revenue is not None else None,
        "prior_year_revenue_effective": None if prior is None else int(prior),
        "prior_year_revenue_source": ctx.prior.source,
        "prior_year_revenue_system": None if ctx.prior.system is None else int(ctx.prior.system),
        "business_start_date": row.business_start_date if row else None,
        "location_code": row.location_code if row else None,
        "provisional_mode": ctx.profile.provisional_mode,
        "vat_reduction_enabled": ctx.profile.vat_reduction_enabled,
        "pit_reduction_enabled": ctx.profile.pit_reduction_enabled,
        "einvoice_status": obligation.status,
        "einvoice_deadline": obligation.deadline,
        "warnings": [warning_view(w) for w in method_conflict_warnings(row, required)],
        "profit_method_enabled": profit_method_enabled(),
        **scope_of(row, required),
    }


async def get_profile(db: AsyncSession, store_id: uuid.UUID, year: int, today: date) -> dict[str, Any]:
    """Hồ sơ năm `year`; chưa có thì trả bản mặc định với `exists = false` (không ghi)."""
    ctx = await load_context(db, store_id, year, today)
    required = await method_requirement(db, store_id, year, ctx.profile_row, ctx.prior.amount)
    return _view(ctx, compute(ctx.profile, ctx.rules, ctx.inputs), today, required)


async def _lock_profiles(
    db: AsyncSession, store_id: uuid.UUID, year: int,
) -> tuple[TaxProfile, bool, Optional[TaxProfile]]:
    """Khóa hồ sơ Y-1, Y, Y+1 (nếu có) theo năm tăng dần; tạo hồ sơ Y rỗng nếu chưa có. Trả (Y, vừa tạo, Y+1).
    Khóa tư vấn theo cửa hàng đi trước, để hai lần lưu đồng thời kể cả khi dòng chưa tồn tại vẫn tuần tự."""
    await db.execute(text("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))"),
                     {"key": f"tax_profile:{store_id}"})

    async def lock(target_year: int) -> Optional[TaxProfile]:
        return (await db.execute(select(TaxProfile).where(
            TaxProfile.store_id == store_id, TaxProfile.tax_year == target_year)
            .with_for_update().execution_options(populate_existing=True))).scalar_one_or_none()

    await lock(year - 1)
    inserted = await db.scalar(
        pg_insert(TaxProfile).values(id=new_uuid7(), store_id=store_id, tax_year=year)
        .on_conflict_do_nothing(index_elements=["store_id", "tax_year"]).returning(TaxProfile.id))
    row = await lock(year)
    return row, inserted is not None, await lock(year + 1)


def _check_business_start(year: int, change: ProfileChange) -> None:
    start = change.business_start_date
    if start is not None and not MIN_BUSINESS_START_YEAR <= start.year <= year:
        raise validation_error("business_start_date", f"year must be between {MIN_BUSINESS_START_YEAR} and {year}")


def _decide(
    year: int, change: ProfileChange, required: Optional[MethodDecision], following: Optional[TaxProfile],
) -> MethodDecision:
    if change.pit_method == PitMethod.PROFIT_BASED and not profit_method_enabled():
        raise profit_unsupported(year)
    required = effective_required(required)
    if required is not None and required.method != change.pit_method:
        raise AppError(TaxErrorCode.TAX_METHOD_LOCKED, "Phương pháp tính thuế TNCN của năm này đã bị khóa", 422,
                       {"required_method": required.method.value, "reason": required.reason.value,
                        "locked_until_year": required.locked_until_year})
    decision = required or free_decision(year, change.pit_method)
    if conflicts_with_next_year(decision, year, following):
        raise AppError(TaxErrorCode.TAX_METHOD_LOCKED, "Hồ sơ năm sau đã lưu theo % doanh thu, xung đột khóa 2 năm",
                       422, {"required_method": following.pit_method, "reason": LockReason.NEXT_YEAR_CONFLICT.value,
                             "locked_until_year": decision.locked_until_year, "conflicting_year": year + 1})
    return decision


def _apply(row: TaxProfile, change: ProfileChange, decision: MethodDecision, user_id: uuid.UUID) -> None:
    row.pit_method, row.method_locked_until_year = decision.method.value, decision.locked_until_year
    row.method_source = decision.source.value
    row.prior_year_revenue = None if change.prior_year_revenue is None else Decimal(change.prior_year_revenue)
    row.business_start_date, row.location_code = change.business_start_date, change.location_code
    row.provisional_mode, row.vat_reduction_enabled = change.provisional_mode.value, change.vat_reduction_enabled
    row.pit_reduction_enabled, row.updated_by = change.pit_reduction_enabled, user_id


async def _decision_for_put(
    db: AsyncSession, store_id: uuid.UUID, year: int, change: ProfileChange, row: TaxProfile,
    following: Optional[TaxProfile],
) -> MethodDecision:
    manual = None if change.prior_year_revenue is None else Decimal(change.prior_year_revenue)
    prior = await resolve_prior_revenue(db, store_id, year, manual)
    return _decide(year, change, await method_requirement(db, store_id, year, row, prior.amount), following)


async def put_profile(
    db: AsyncSession, user: User, year: int, change: ProfileChange, device_id: Optional[str] = None,
) -> None:
    """Lưu hồ sơ trong một giao dịch; người gọi đọc lại bằng `get_profile` sau khi commit."""
    store_id, user_id = user.store_id, user.id
    check_tax_year(year)
    _check_business_start(year, change)
    row, created, following = await _lock_profiles(db, store_id, year)
    try:
        decision = await _decision_for_put(db, store_id, year, change, row, following)
    except AppError:
        await db.rollback()  # bỏ dòng hồ sơ rỗng vừa tạo (nếu có)
        raise
    before = None if created else _snapshot(row)
    _apply(row, change, decision, user_id)
    await db.flush()
    after = _snapshot(row)
    if before != after:
        audit(db, store_id=store_id, user_id=user_id, module="TAX", action="PROFILE_UPDATE", entity="TaxProfile",
              entity_id=row.id, summary=f"Cập nhật hồ sơ thuế năm {year}", before=before, after=after,
              device_id=device_id)
    await db.commit()

"""Declaration writes: save DRAFT, finalize, amend, mark submitted (ADR-M11-0001 7.4, 8; spec 4.3, 16 points 11, 15, 19).

Every write is ONE transaction. Lock order is fixed, so no two flows lock in opposite order:
`tax_profiles` (FOR UPDATE here, FOR SHARE in the M9 period lock) then `tax_declarations`. Submitted is the exception:
it only changes a row that is already FINALIZED, so it locks the declaration row alone (ADR 8).

`storeId` comes from the user only. A declaration of another store is NOT_FOUND. Source data is read after the
profile lock is held and under READ COMMITTED (the default), so a source row committed while we waited is seen.
Reads for preview, list and detail live in `declaration_queries.py`.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import datetime, timedelta
from typing import Any, Optional

from sqlalchemy import delete, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, is_unique_violation, not_found, validation_error
from app.core.ids import new_uuid7
from app.db.enum import DeclarationStatus
from app.db.models.tax import TaxDeclaration, TaxDeclarationLine, TaxProfile
from app.db.models.user import User
from app.modules.tax.engine.codes import PeriodType, WarningCode
from app.modules.tax.engine.types import Severity
from app.modules.tax.service.codes import TaxErrorCode
from app.modules.tax.service.declaration_calc import DeclarationSpec, Evaluation, evaluate, spec_of, validate_spec
from app.modules.tax.service.declaration_result import CLOSED_STATUSES, TOTAL_COLUMNS, warning_json
from app.modules.tax.service.summary import unsupported_products_of
from app.services.audit import audit
from app.services.ledger import vn_date

SUBMITTED_FUTURE_TOLERANCE = timedelta(minutes=5)
_PERIOD_LABELS = {PeriodType.ANNUAL_NOTICE: "thông báo doanh thu năm", PeriodType.ANNUAL_SETTLEMENT: "quyết toán năm"}


@dataclass(frozen=True, slots=True)
class WriteContext:
    """Who writes, when, and from which device. Read `user.store_id` and `user.id` first in each service function:
    a rollback or commit expires the loaded user."""

    user: User
    now: datetime
    device_id: Optional[str] = None


@dataclass(frozen=True, slots=True)
class Submission:
    """What the user typed in when recording a filing on the tax portal."""

    submitted_at: datetime
    reference: str


def _label(spec: DeclarationSpec) -> str:
    name = f"quý {spec.period_no}" if spec.period_type == PeriodType.QUARTER else _PERIOD_LABELS[spec.period_type]
    return f"{name} {spec.tax_year}"


def _snapshot(row: TaxDeclaration) -> dict[str, Any]:
    return {"status": row.status, "amendment_no": row.amendment_no, "inputs_hash": row.inputs_hash,
            "revenue_total": int(row.revenue_total), "vat_payable": int(row.vat_payable),
            "pit_payable": int(row.pit_payable)}


async def _lock_profile(db: AsyncSession, store_id: uuid.UUID, year: int) -> None:
    """Year-level lock for every declaration write. A declaration needs a stored profile (422 otherwise)."""
    found = await db.scalar(select(TaxProfile.id).where(TaxProfile.store_id == store_id, TaxProfile.tax_year == year)
                            .with_for_update())
    if found is None:
        raise AppError(TaxErrorCode.TAX_PROFILE_REQUIRED, "Chưa có hồ sơ thuế của năm này", 422, {"tax_year": year})


async def _lock_period(db: AsyncSession, store_id: uuid.UUID, spec: DeclarationSpec) -> list[TaxDeclaration]:
    """All versions of the period, newest amendment first."""
    stmt = (select(TaxDeclaration).where(
        TaxDeclaration.store_id == store_id, TaxDeclaration.tax_year == spec.tax_year,
        TaxDeclaration.period_type == spec.period_type.value, TaxDeclaration.period_no == spec.period_no)
        .order_by(TaxDeclaration.amendment_no.desc()).with_for_update().execution_options(populate_existing=True))
    return list((await db.execute(stmt)).scalars())


async def _lock_declaration(db: AsyncSession, store_id: uuid.UUID, declaration_id: uuid.UUID) -> TaxDeclaration:
    row = (await db.execute(select(TaxDeclaration).where(
        TaxDeclaration.id == declaration_id, TaxDeclaration.store_id == store_id)
        .with_for_update().execution_options(populate_existing=True))).scalar_one_or_none()
    if row is None:
        raise not_found("Không tìm thấy tờ khai.")
    return row


async def _year_of(db: AsyncSession, store_id: uuid.UUID, declaration_id: uuid.UUID) -> int:
    year = await db.scalar(select(TaxDeclaration.tax_year).where(
        TaxDeclaration.id == declaration_id, TaxDeclaration.store_id == store_id))
    if year is None:
        raise not_found("Không tìm thấy tờ khai.")
    return year


# Ghi kết quả đã tính vào hàng TaxDeclaration: mã mẫu, hạn nộp, bộ luật, mã băm, result_json và các cột
# tổng.
def _fill(row: TaxDeclaration, ev: Evaluation) -> None:
    row.form_code, row.due_date, row.rule_set_id = ev.form_code, ev.due_date, ev.rule_set_id
    row.engine_version, row.inputs_hash, row.result_json = ev.result.engine_version, ev.inputs_hash, ev.result_json
    for name in TOTAL_COLUMNS:
        setattr(row, name, ev.totals[name])


# Xóa dòng chi tiết cũ rồi thêm dòng mới của lần tính này.
async def _replace_lines(db: AsyncSession, declaration_id: uuid.UUID, lines: list[dict[str, Any]]) -> None:
    await db.execute(delete(TaxDeclarationLine).where(TaxDeclarationLine.declaration_id == declaration_id))
    db.add_all(TaxDeclarationLine(declaration_id=declaration_id, **line) for line in lines)


# Tạo hàng TaxDeclaration mới ở trạng thái nháp.
def _new_row(ev: Evaluation, user_id: uuid.UUID, store_id: uuid.UUID, amendment_no: int,
             supersedes_id: Optional[uuid.UUID]) -> TaxDeclaration:
    spec = ev.spec
    row = TaxDeclaration(
        id=new_uuid7(), store_id=store_id, tax_year=spec.tax_year, period_type=spec.period_type.value,
        period_no=spec.period_no, amendment_no=amendment_no, supersedes_id=supersedes_id,
        status=DeclarationStatus.DRAFT.value, created_by=user_id)
    _fill(row, ev)
    return row


# Ghi bản nháp xuống CSDL; mỗi kỳ chỉ có một bản nháp, trùng thì lỗi 409.
async def _flush_unique_draft(db: AsyncSession, store_id: uuid.UUID, spec: DeclarationSpec) -> None:
    """Flush the new or recomputed DRAFT; `uq_tax_declarations_one_draft` is the last guard behind the profile lock.

    Any unique violation is reported as 409 TAX_DRAFT_EXISTS (with the existing draft id when it can be found). The
    table also has `uq_tax_declarations_period_amendment` (store, period, amendment_no); the period lock already
    serializes writers so it cannot normally fire, but if it did it would be reported the same way. The two can be told
    apart by the violated constraint name (`constraint_name` of the driver error) if that ever matters."""
    try:
        await db.flush()
    except IntegrityError as exc:
        await db.rollback()
        if not is_unique_violation(exc):
            raise
        draft_id = await db.scalar(select(TaxDeclaration.id).where(
            TaxDeclaration.store_id == store_id, TaxDeclaration.tax_year == spec.tax_year,
            TaxDeclaration.period_type == spec.period_type.value, TaxDeclaration.period_no == spec.period_no,
            TaxDeclaration.status == DeclarationStatus.DRAFT.value))
        raise AppError(TaxErrorCode.TAX_DRAFT_EXISTS, "Kỳ này đã có bản nháp", 409,
                       None if draft_id is None else {"declaration_id": str(draft_id)}) from exc


# Lập bản nháp tờ khai của một kỳ, hoặc tính lại bản nháp có sẵn; kỳ đã chốt thì phải lập tờ khai bổ sung.
async def save_draft(db: AsyncSession, ctx: WriteContext, spec: DeclarationSpec) -> tuple[uuid.UUID, bool]:
    """Create the DRAFT of a period (created = True) or recompute the existing one in place (created = False).
    The latest version being FINALIZED or SUBMITTED is 409 TAX_DECLARATION_FINALIZED: use amend."""
    store_id, user_id, now, device_id = ctx.user.store_id, ctx.user.id, ctx.now, ctx.device_id
    validate_spec(spec)
    await _lock_profile(db, store_id, spec.tax_year)
    versions = await _lock_period(db, store_id, spec)
    latest = versions[0] if versions else None
    if latest is not None and latest.status in CLOSED_STATUSES:
        raise AppError(TaxErrorCode.TAX_DECLARATION_FINALIZED, "Kỳ đã chốt, hãy lập tờ khai bổ sung", 409,
                       {"declaration_id": str(latest.id), "status": latest.status})
    ev = await evaluate(db, store_id, spec, vn_date(now))
    created = latest is None
    if created:
        row, before = _new_row(ev, user_id, store_id, 0, None), None
        db.add(row)
    else:
        row, before = latest, _snapshot(latest)
        _fill(row, ev)
    await _flush_unique_draft(db, store_id, spec)
    await _replace_lines(db, row.id, ev.lines)
    audit(db, store_id=store_id, user_id=user_id, module="TAX", action="DECLARATION_DRAFT", entity="TaxDeclaration",
          entity_id=row.id, summary=f"{'Lập' if created else 'Tính lại'} bản nháp tờ khai {_label(spec)}",
          before=before, after=_snapshot(row), device_id=device_id)
    declaration_id = row.id
    await db.commit()
    return declaration_id, created


def _blocking_details(ev: Evaluation) -> dict[str, Any]:
    return {"warnings": [warning_json(w) for w in ev.warnings if w.severity == Severity.BLOCKING]}


async def _out_of_scope(db: AsyncSession, store_id: uuid.UUID, ev: Evaluation) -> AppError:
    details = _blocking_details(ev)
    if any(w.code == WarningCode.UNSUPPORTED_INDUSTRY for w in ev.warnings):
        products = await unsupported_products_of(db, store_id, ev.ctx, ev.result)
        details["unsupported_products"] = [
            {"product_id": str(p["product_id"]), "name": p["name"], "industry_code": p["industry_code"]}
            for p in products]
    return AppError(TaxErrorCode.TAX_OUT_OF_SCOPE, "Tờ khai có phần ngoài phạm vi hỗ trợ, chưa chốt được", 422, details)


# Chốt bản nháp: kỳ phải đã kết thúc, mã băm gửi lên phải khớp số liệu hiện tại và không có cảnh báo mức
# chặn.
async def finalize(db: AsyncSession, ctx: WriteContext, declaration_id: uuid.UUID, claimed_hash: str) -> uuid.UUID:
    """Freeze a DRAFT. The caller sends the `inputs_hash` of the preview it looked at; a recomputed hash that differs
    is 409 TAX_DRAFT_STALE. Finalizing an already closed declaration with the same hash is an idempotent replay."""
    store_id, user_id, now, device_id = ctx.user.store_id, ctx.user.id, ctx.now, ctx.device_id
    await _lock_profile(db, store_id, await _year_of(db, store_id, declaration_id))
    row = await _lock_declaration(db, store_id, declaration_id)
    if row.status != DeclarationStatus.DRAFT.value:
        if claimed_hash == row.inputs_hash:
            return row.id
        raise AppError(TaxErrorCode.TAX_DECLARATION_FINALIZED, "Tờ khai đã được chốt", 409,
                       {"status": row.status})
    spec, today = spec_of(row), vn_date(now)
    if today <= spec.period_last_day:
        raise AppError(TaxErrorCode.TAX_PERIOD_NOT_ENDED, "Kỳ thuế chưa kết thúc, chưa chốt được", 422,
                       {"period_last_day": spec.period_last_day.isoformat()})
    ev = await evaluate(db, store_id, spec, today)
    if ev.inputs_hash != claimed_hash:
        raise AppError(TaxErrorCode.TAX_DRAFT_STALE, "Số liệu nguồn đã đổi, hãy tính lại và xem lại tờ khai", 409,
                       {"current_inputs_hash": ev.inputs_hash})
    if ev.blocked:
        raise await _out_of_scope(db, store_id, ev)
    before = _snapshot(row)
    _fill(row, ev)
    row.status, row.finalized_at = DeclarationStatus.FINALIZED.value, now
    await _replace_lines(db, row.id, ev.lines)
    audit(db, store_id=store_id, user_id=user_id, module="TAX", action="DECLARATION_FINALIZE",
          entity="TaxDeclaration", entity_id=row.id, summary=f"Chốt tờ khai {_label(spec)}",
          before=before, after=_snapshot(row), device_id=device_id)
    declaration_id = row.id
    await db.commit()
    return declaration_id


# Lập tờ khai bổ sung từ tờ khai đã chốt hoặc đã nộp.
async def amend(db: AsyncSession, ctx: WriteContext, declaration_id: uuid.UUID) -> uuid.UUID:
    """New DRAFT `amendment_no + 1` from the latest closed version of the period."""
    store_id, user_id, now, device_id = ctx.user.store_id, ctx.user.id, ctx.now, ctx.device_id
    await _lock_profile(db, store_id, await _year_of(db, store_id, declaration_id))
    source = await _lock_declaration(db, store_id, declaration_id)
    spec = spec_of(source)
    versions = await _lock_period(db, store_id, spec)
    draft = next((v for v in versions if v.status == DeclarationStatus.DRAFT.value), None)
    if draft is not None:
        raise AppError(TaxErrorCode.TAX_DRAFT_EXISTS, "Kỳ này đang có bản nháp", 409,
                       {"declaration_id": str(draft.id)})
    latest = versions[0]
    if latest.id != source.id:
        raise AppError(TaxErrorCode.TAX_NOT_LATEST_AMENDMENT, "Chỉ lập tờ khai bổ sung từ bản mới nhất của kỳ", 409,
                       {"latest_id": str(latest.id), "latest_amendment_no": latest.amendment_no})
    ev = await evaluate(db, store_id, spec, vn_date(now))
    row = _new_row(ev, user_id, store_id, latest.amendment_no + 1, latest.id)
    db.add(row)
    await _flush_unique_draft(db, store_id, spec)
    await _replace_lines(db, row.id, ev.lines)
    audit(db, store_id=store_id, user_id=user_id, module="TAX", action="DECLARATION_AMEND", entity="TaxDeclaration",
          entity_id=row.id, summary=f"Lập tờ khai bổ sung lần {row.amendment_no} cho {_label(spec)}",
          before={"supersedes_id": str(latest.id), "amendment_no": latest.amendment_no}, after=_snapshot(row),
          device_id=device_id)
    new_id = row.id
    await db.commit()
    return new_id


async def _is_latest(db: AsyncSession, row: TaxDeclaration) -> bool:
    """True when no later amendment of the same period exists. The caller holds the row lock, and an amendment is
    always created from the latest row under the lock of that row, so the answer cannot change under us."""
    newer = await db.scalar(select(TaxDeclaration.id).where(
        TaxDeclaration.store_id == row.store_id, TaxDeclaration.tax_year == row.tax_year,
        TaxDeclaration.period_type == row.period_type, TaxDeclaration.period_no == row.period_no,
        TaxDeclaration.amendment_no > row.amendment_no).limit(1))
    return newer is None


def _check_submission_clock(submission: Submission, now: datetime) -> None:
    """Checks that need no row: the time has a timezone and is not in the future."""
    if submission.submitted_at.tzinfo is None:
        raise validation_error("submitted_at", "must include a timezone")
    if submission.submitted_at > now + SUBMITTED_FUTURE_TOLERANCE:
        raise validation_error("submitted_at", "must not be in the future")


# Ghi nhận tờ khai đã nộp trên cổng thuế, kèm ngày nộp và mã tham chiếu.
async def mark_submitted(
    db: AsyncSession, ctx: WriteContext, declaration_id: uuid.UUID, submission: Submission,
) -> uuid.UUID:
    """Record by hand that the declaration was filed on the tax portal. Only a FINALIZED one, and only the latest
    amendment of its period (409 TAX_NOT_LATEST_AMENDMENT: an older version was replaced by a newer one). The time
    cannot precede `finalized_at` (400). Recording the same reference and time again is a replay; anything else on a
    SUBMITTED one is 409 TAX_DECLARATION_FINALIZED."""
    store_id, user_id, now, device_id = ctx.user.store_id, ctx.user.id, ctx.now, ctx.device_id
    _check_submission_clock(submission, now)
    row = await _lock_declaration(db, store_id, declaration_id)
    if row.status == DeclarationStatus.DRAFT.value:
        raise AppError(TaxErrorCode.TAX_DECLARATION_NOT_FINALIZED, "Tờ khai chưa chốt, chưa ghi nhận đã nộp được", 409)
    if row.status == DeclarationStatus.SUBMITTED.value:
        if row.submission_ref == submission.reference and row.submitted_at == submission.submitted_at:
            return row.id
        raise AppError(TaxErrorCode.TAX_DECLARATION_FINALIZED, "Tờ khai đã được ghi nhận đã nộp", 409,
                       {"status": row.status})
    if row.finalized_at is not None and submission.submitted_at < row.finalized_at:
        raise validation_error("submitted_at", "must not be before the declaration was finalized")
    if not await _is_latest(db, row):
        raise AppError(TaxErrorCode.TAX_NOT_LATEST_AMENDMENT, "Chỉ ghi nhận đã nộp cho bản mới nhất của kỳ", 409)
    before = _snapshot(row)
    row.status, row.submitted_at, row.submission_ref = (
        DeclarationStatus.SUBMITTED.value, submission.submitted_at, submission.reference)
    audit(db, store_id=store_id, user_id=user_id, module="TAX", action="DECLARATION_SUBMITTED",
          entity="TaxDeclaration", entity_id=row.id, summary=f"Ghi nhận đã nộp tờ khai {_label(spec_of(row))}",
          before=before, after={**_snapshot(row), "submission_ref": submission.reference,
                                "submitted_at": submission.submitted_at.isoformat()}, device_id=device_id)
    declaration_id = row.id
    await db.commit()
    return declaration_id

"""Declaration reads: preview (nothing stored), detail with `source_changed`, and the keyset list (ADR-M11-0001 7.3).

All functions are read only and are called inside `begin_snapshot` (REPEATABLE READ READ ONLY). Every query filters by
`store_id`; a declaration of another store is NOT_FOUND.
"""
from __future__ import annotations

import logging
import uuid
from datetime import date
from typing import Any, Optional

from sqlalchemy import func, select, tuple_
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, not_found
from app.core.pagination import clamp_limit, decode_keyset, encode_keyset
from app.db.enum import DeclarationStatus
from app.db.models.tax import TaxDeclaration, TaxDeclarationLine
from app.modules.tax.engine.codes import PeriodType
from app.modules.tax.engine.types import Severity, TaxWarning
from app.modules.tax.service.codes import ServiceWarningCode, TaxErrorCode
from app.modules.tax.service.declaration_calc import DeclarationSpec, Evaluation, evaluate, spec_of
from app.modules.tax.service.declaration_result import CLOSED_STATUSES, TOTAL_COLUMNS, payable_total
from app.modules.tax.service.warnings import warning_view

logger = logging.getLogger(__name__)
_CURSOR_KEYS = ("y", "t", "n", "a")
_EXPECTED_UNKNOWN = frozenset((TaxErrorCode.TAX_PROFIT_METHOD_UNSUPPORTED, TaxErrorCode.TAX_OUT_OF_SCOPE))
_LINE_MONEY_FIELDS = frozenset(("revenue_cum", "revenue_period", "vat_cum", "vat_period", "pit_taxable_revenue", "pit_cum",
                                "pit_period", "expense_amount"))
_LINE_FIELDS = ("line_kind", "industry_code", "is_vat_reduced_20", "revenue_cum", "revenue_period", "vat_cum",
                "vat_period", "pit_taxable_revenue", "pit_cum", "pit_period", "expense_group", "expense_amount")


def _int(value: Any) -> Optional[int]:
    return None if value is None else int(value)


def is_overdue(row: TaxDeclaration, today: date, is_latest: bool = True) -> bool:
    """Past the due date (Vietnam calendar day `today`), not yet SUBMITTED, and the latest version of its period (a
    replaced amendment is never overdue). The due day itself is not overdue."""
    return is_latest and row.status != DeclarationStatus.SUBMITTED.value and today > row.due_date


def payable_known(period_type: str, quarters: list[dict[str, Any]]) -> bool:
    """False when the figures of a quarter declaration leave something out: the quarter could not be computed, or only
    part of it could (revenue of an unsupported industry has no tax). Zero payable would then be a wrong answer."""
    if str(period_type) != PeriodType.QUARTER.value or not quarters:
        return True
    last = quarters[-1]
    return bool(last.get("computed")) and not last.get("partial")


def _payable_fields(period_type: str, quarters: list[dict[str, Any]], vat: int, pit: int) -> dict[str, Any]:
    known = payable_known(period_type, quarters)
    return {"payable_known": known, "total_payable": payable_total(vat, pit) if known else None}


def item_view(row: TaxDeclaration, today: date, is_latest: bool) -> dict[str, Any]:
    """List row: no `result_json`, no lines."""
    return {
        "id": row.id, "tax_year": row.tax_year, "period_type": row.period_type, "period_no": row.period_no,
        "form_code": row.form_code, "amendment_no": row.amendment_no, "supersedes_id": row.supersedes_id,
        "status": row.status, "due_date": row.due_date, "finalized_at": row.finalized_at,
        "submitted_at": row.submitted_at, "submission_ref": row.submission_ref, "inputs_hash": row.inputs_hash,
        "is_latest": is_latest, "is_overdue": is_overdue(row, today, is_latest),
        **{name: _int(getattr(row, name)) for name in TOTAL_COLUMNS},
        **_payable_fields(row.period_type, (row.result_json or {}).get("quarters", []),
                          int(row.vat_payable), int(row.pit_payable)),
    }


def _latest_amendment_stmt(store_id: uuid.UUID):
    """Highest `amendment_no` of the period; callers add the period filter (always filtered by store)."""
    return select(func.max(TaxDeclaration.amendment_no)).where(TaxDeclaration.store_id == store_id)


def _line_view(line: TaxDeclarationLine) -> dict[str, Any]:
    return {name: (_int(getattr(line, name)) if name in _LINE_MONEY_FIELDS else getattr(line, name))
            for name in _LINE_FIELDS}


def _body(result_json: dict[str, Any]) -> dict[str, Any]:
    return {
        "rule_set_code": result_json["rule_set_code"], "engine_version": result_json["engine_version"],
        "pit_method": result_json["pit_method"], "provisional_mode": result_json["provisional_mode"],
        "through_quarter": result_json["through_quarter"], "manual_inputs": result_json["manual_inputs"],
        "blocked": result_json["blocked"], "warnings": list(result_json["warnings"]),
        "result": {"quarters": result_json["quarters"], "settlement": result_json["settlement"]},
    }


def preview_view(ev: Evaluation, today: date) -> dict[str, Any]:
    """Preview: the same shape as a stored declaration with no id and no status (`period_ended` tells whether the
    period could be finalized today)."""
    spec = ev.spec
    return {
        "id": None, "tax_year": spec.tax_year, "period_type": spec.period_type.value, "period_no": spec.period_no,
        "form_code": ev.form_code, "amendment_no": None, "supersedes_id": None, "status": None,
        "due_date": ev.due_date, "finalized_at": None, "submitted_at": None, "submission_ref": None,
        "inputs_hash": ev.inputs_hash, **{name: ev.totals[name] for name in TOTAL_COLUMNS},
        **_payable_fields(spec.period_type.value, ev.result_json["quarters"],
                          int(ev.totals["vat_payable"]), int(ev.totals["pit_payable"])),
        **_body(ev.result_json), "lines": [{name: line.get(name) for name in _LINE_FIELDS} for line in ev.lines],
        "source_changed": None, "period_ended": today > spec.period_last_day, "is_latest": None, "is_overdue": None,
    }


async def preview(db: AsyncSession, store_id: uuid.UUID, spec: DeclarationSpec, today: date) -> dict[str, Any]:
    return preview_view(await evaluate(db, store_id, spec, today), today)


async def _source_changed(db: AsyncSession, store_id: uuid.UUID, row: TaxDeclaration, today: date) -> Optional[bool]:
    """Recompute a closed declaration from today's sources and compare hashes. A form that no longer applies (revenue
    moved above the threshold) counts as changed. Any other business error (for example a rule set that no longer
    covers the year) makes the answer unknown: None, logged, and the detail still opens."""
    try:
        return (await evaluate(db, store_id, spec_of(row), today)).inputs_hash != row.inputs_hash
    except AppError as exc:
        if exc.code == TaxErrorCode.TAX_DECLARATION_NOT_APPLICABLE:
            return True
        if exc.code not in _EXPECTED_UNKNOWN:   # scope decisions are expected, not worth a warning per read
            logger.warning("source_changed unknown for declaration %s: %s", row.id, exc.code)
        return None


async def get_declaration(db: AsyncSession, store_id: uuid.UUID, declaration_id: uuid.UUID, today: date) -> dict[str, Any]:
    row = (await db.execute(select(TaxDeclaration).where(
        TaxDeclaration.id == declaration_id, TaxDeclaration.store_id == store_id))).scalar_one_or_none()
    if row is None:
        raise not_found("Không tìm thấy tờ khai.")
    lines = (await db.execute(select(TaxDeclarationLine).where(TaxDeclarationLine.declaration_id == row.id)
                              .order_by(TaxDeclarationLine.line_kind, TaxDeclarationLine.industry_code,
                                        TaxDeclarationLine.is_vat_reduced_20, TaxDeclarationLine.expense_group))
             ).scalars().all()
    body, changed = _body(row.result_json), None
    if row.status in CLOSED_STATUSES:
        changed = await _source_changed(db, store_id, row, today)
        if changed:
            body["warnings"].append(warning_view(TaxWarning(
                ServiceWarningCode.SOURCE_CHANGED_AFTER_FINALIZE, Severity.WARNING, None, {})))
    latest_no = await db.scalar(_latest_amendment_stmt(store_id).where(
        TaxDeclaration.tax_year == row.tax_year, TaxDeclaration.period_type == row.period_type,
        TaxDeclaration.period_no == row.period_no))
    return {**item_view(row, today, row.amendment_no == latest_no), **body, "lines": [_line_view(line) for line in lines],
            "source_changed": changed,
            "period_ended": None}


def _decode_cursor(cursor: Optional[str]) -> Optional[tuple[int, str, int, int]]:
    data = decode_keyset(cursor, _CURSOR_KEYS)
    if data is None:
        return None
    try:
        return int(data["y"]), data["t"], int(data["n"]), int(data["a"])
    except ValueError as exc:
        raise AppError("VALIDATION_FAILED", "cursor không hợp lệ", 400,
                       {"fields": [{"field": "cursor", "message": "invalid"}]}) from exc


async def list_declarations(
    db: AsyncSession, store_id: uuid.UUID, today: date, *, tax_year: Optional[int], period_type: Optional[PeriodType],
    status: Optional[DeclarationStatus], limit: int, cursor: Optional[str],
) -> dict[str, Any]:
    """Newest first: (`tax_year`, `period_type`, `period_no`, `amendment_no`) all descending, keyset paged."""
    limit = clamp_limit(limit)
    after = _decode_cursor(cursor)
    key = tuple_(TaxDeclaration.tax_year, TaxDeclaration.period_type, TaxDeclaration.period_no,
                 TaxDeclaration.amendment_no)
    stmt = select(TaxDeclaration).where(TaxDeclaration.store_id == store_id)
    if tax_year is not None:
        stmt = stmt.where(TaxDeclaration.tax_year == tax_year)
    if period_type is not None:
        stmt = stmt.where(TaxDeclaration.period_type == period_type.value)
    if status is not None:
        stmt = stmt.where(TaxDeclaration.status == status.value)
    if after is not None:
        stmt = stmt.where(key < tuple_(*after))
    rows = list((await db.execute(stmt.order_by(
        TaxDeclaration.tax_year.desc(), TaxDeclaration.period_type.desc(), TaxDeclaration.period_no.desc(),
        TaxDeclaration.amendment_no.desc()).limit(limit + 1))).scalars())
    next_cursor = None
    if len(rows) > limit:
        rows = rows[:limit]
        last = rows[-1]
        next_cursor = encode_keyset({"y": str(last.tax_year), "t": last.period_type, "n": str(last.period_no),
                                     "a": str(last.amendment_no)})
    latest = await _latest_by_period(db, store_id, rows)
    return {"items": [item_view(r, today, r.amendment_no == latest[(r.tax_year, r.period_type, r.period_no)])
                      for r in rows], "next_cursor": next_cursor}


async def _latest_by_period(
    db: AsyncSession, store_id: uuid.UUID, rows: list[TaxDeclaration],
) -> dict[tuple[int, str, int], int]:
    """Highest `amendment_no` of every period on the page, in ONE grouped query (the page itself may hold only
    older versions, so the max cannot come from the page rows)."""
    periods = {(r.tax_year, r.period_type, r.period_no) for r in rows}
    if not periods:
        return {}
    stmt = (select(TaxDeclaration.tax_year, TaxDeclaration.period_type, TaxDeclaration.period_no,
                   func.max(TaxDeclaration.amendment_no))
            .where(TaxDeclaration.store_id == store_id,
                   tuple_(TaxDeclaration.tax_year, TaxDeclaration.period_type, TaxDeclaration.period_no).in_(periods))
            .group_by(TaxDeclaration.tax_year, TaxDeclaration.period_type, TaxDeclaration.period_no))
    return {(y, t, n): m for y, t, n, m in (await db.execute(stmt)).all()}


async def paid_in_quarters(db: AsyncSession, store_id: uuid.UUID, tax_year: int) -> tuple[int, int]:
    """(VAT, PIT) to pay summed over the quarterly declarations of the year, each quarter in its latest submitted version.

    Only positive amounts count: a negative quarter is not a payment. PosTax does not see the bank payment, only the
    quarters the owner recorded as submitted (Nghị định 68 Điều 12.2 is what makes the surplus refundable)."""
    rows = (await db.execute(select(TaxDeclaration).where(
        TaxDeclaration.store_id == store_id, TaxDeclaration.tax_year == tax_year,
        TaxDeclaration.period_type == PeriodType.QUARTER.value,
        TaxDeclaration.status == DeclarationStatus.SUBMITTED.value))).scalars()
    latest: dict[int, TaxDeclaration] = {}
    for row in rows:
        if row.period_no not in latest or row.amendment_no > latest[row.period_no].amendment_no:
            latest[row.period_no] = row
    vat = sum(max(row.vat_payable or 0, 0) for row in latest.values())
    pit = sum(max(row.pit_payable or 0, 0) for row in latest.values())
    return vat, pit


async def has_paid_quarters(db: AsyncSession, store_id: uuid.UUID, tax_year: int) -> bool:
    """True when a submitted quarter of the year shows tax to pay (the household has paid something to get back)."""
    return sum(await paid_in_quarters(db, store_id, tax_year)) > 0


async def overpaid_of_year(db: AsyncSession, store_id: uuid.UUID, declaration: dict) -> tuple[int, int]:
    """(VAT, PIT) paid in the quarters beyond what the annual declaration owes: the surplus section E of 01/TKN-CNKD
    asks the tax office to refund or offset. A notice of a household at 1 billion or less owes nothing, so the whole
    paid amount is surplus; an annual figure above that is taken off first."""
    vat, pit = await paid_in_quarters(db, store_id, declaration["tax_year"])
    return (max(vat - max(declaration.get("vat_payable") or 0, 0), 0),
            max(pit - max(declaration.get("pit_payable") or 0, 0), 0))

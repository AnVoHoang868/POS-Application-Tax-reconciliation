"""Báo cáo sổ quỹ (ADR-M9-0001 E9, mục 8). Chỉ đọc; người gọi phải là `can_view_balances` (kiểm ở router).

Công thức (I-05): tồn đầu = tổng mọi dòng sổ cái trước 00:00 VN của `from`; thu/chi = tổng dòng trong kỳ;
tồn cuối = tồn đầu + thu - chi. Không dùng `balance_after` của dòng cuối trước kỳ.
Chuyển quỹ gộp hai chân vào thu/chi khi xem tất cả tài khoản (D-04), `breakdown` tách theo txn_type.
"""
from __future__ import annotations

import uuid
from datetime import date, datetime
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, not_found
from app.core.pagination import decode_keyset, encode_keyset
from app.db.models.expense import Expense
from app.db.models.user import User
from app.modules.accounts.service import AccountService
from app.modules.expenses.common import (
    begin_snapshot, day_after_start_utc, iso_utc, keyset_after, parse_iso, validation_error, vn_day_start_utc,
)
from app.modules.expenses.schemas import BreakdownOut, CashbookReport, ReportEntry
from app.modules.expenses.service import EXPENSE_REF, EXPENSE_VOID_REF
from app.services import ledger

MAX_REPORT_DAYS = 366
LEDGER_REFS = (EXPENSE_REF, EXPENSE_VOID_REF)


class ReportService:
    @staticmethod
    async def report(db: AsyncSession, user: User, *, date_from: date, date_to: date,
                     account_id: Optional[uuid.UUID], limit: int, cursor: Optional[str],
                     now: datetime) -> CashbookReport:
        store_id = user.store_id
        if date_from > date_to:
            raise validation_error("from", "from must be <= to")
        if (date_to - date_from).days + 1 > MAX_REPORT_DAYS:
            raise AppError("REPORT_RANGE_TOO_LARGE", "Kỳ báo cáo quá dài", 400, {"max_days": MAX_REPORT_DAYS})
        decoded = decode_keyset(cursor, ("t", "i", "a"))
        after = keyset_after(decoded)
        if account_id is not None and not await AccountService.exists_in_store(db, store_id, account_id):
            raise not_found("Không tìm thấy tài khoản.")  # D-07

        as_of = parse_iso(decoded["a"]) if decoded is not None else now
        start = vn_day_start_utc(date_from)
        end = day_after_start_utc(date_to)
        end_eff = min(end, as_of)
        opening_cut = min(start, as_of)  # kỳ ở tương lai: tồn đầu = số dư hiện tại, kỳ rỗng
        has_period = end_eff > start

        await begin_snapshot(db)  # Q1-Q3 cùng một ảnh chụp
        opening = await ledger.sum_before(db, store_id, account_id, opening_cut)
        breakdown = await ledger.period_breakdown(db, store_id, account_id, start, end_eff) if has_period else []
        total = await ledger.count_entries(db, store_id, account_id, start, end_eff) if has_period else 0
        rows = await ledger.list_entries(db, store_id, account_id, start, end_eff, after, limit + 1) \
            if has_period else []

        next_cursor = None
        if len(rows) > limit:
            rows = rows[:limit]
            last = rows[-1][0]
            next_cursor = encode_keyset({"t": iso_utc(last.occurred_at), "i": str(last.id), "a": iso_utc(as_of)})

        # gắn expense_code (ADR 8.4): truy vấn phía M9, không JOIN từ ledger
        ref_ids = {t.ref_id for t, _ in rows if t.ref_type in LEDGER_REFS and t.ref_id is not None}
        codes: dict[uuid.UUID, str] = {}
        if ref_ids:
            codes = {r.id: r.expense_code for r in (await db.execute(
                select(Expense.id, Expense.expense_code).where(Expense.store_id == store_id,
                                                               Expense.id.in_(ref_ids)))).all()}

        total_in = sum(b["total_in"] for b in breakdown)
        total_out = sum(b["total_out"] for b in breakdown)
        return CashbookReport(
            account_id=account_id, from_=date_from, to=date_to, as_of=as_of,
            opening_balance=opening, total_in=total_in, total_out=total_out,
            closing_balance=opening + total_in - total_out,
            breakdown=[BreakdownOut(**b) for b in breakdown],
            items=[ReportEntry(
                id=t.id, account_id=t.account_id, account_name=name, txn_type=t.txn_type,
                signed_amount=t.signed_amount, balance_after=t.balance_after, ref_type=t.ref_type, ref_id=t.ref_id,
                expense_code=codes.get(t.ref_id) if t.ref_type in LEDGER_REFS else None,
                note=t.note, created_by=t.created_by, occurred_at=t.occurred_at) for t, name in rows],
            next_cursor=next_cursor, total=total)

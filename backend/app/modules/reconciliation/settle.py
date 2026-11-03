"""Matching and settling steps shared by every M10 writer: statement import, manual entry and rematch.

One algorithm (`matching.match_lines`), one confirmation path (M5 `bank_match`), one lock order (ADR-M10-0001 8.1):
advisory lock of the account (done by the caller, `txn_guard`) -> `reconciliations` rows (the caller, rematch only) ->
invoices by id ascending (`decide_and_lock`) -> account (inside M5 `confirm_by_bank_match`) -> inserts. A caller must
decide and lock invoices BEFORE it inserts a row that references the account (an INSERT takes a FOR KEY SHARE lock on
the `accounts` row, which blocks a cashier's `SELECT ... FOR UPDATE` and could deadlock with the invoice lock).
"""
from __future__ import annotations

import uuid
from datetime import datetime

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.ids import new_uuid7
from app.db.enum import ReconciliationProcessingStatus
from app.db.models.reconciliation import Reconciliation
from app.db.models.user import User
from app.modules.pos import bank_match
from app.modules.reconciliation import matching
from app.modules.reconciliation.matching import BankLine, Decision, MatchResult, Reason

RESOLVED_RESULTS = (MatchResult.MATCHED, MatchResult.MANUAL_CONFIRMED)   # created RESOLVED, nothing left to decide


async def match_on_snapshots(db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID, lines: list[BankLine],
                             now: datetime) -> tuple[list[Decision], dict[str, bank_match.PaymentSnapshot]]:
    """Matching on unlocked M5 snapshots (one query per 1,000 codes). Returns the decisions and the code lookup."""
    codes = {code for line in lines if line.is_credit for code in matching.extract_transfer_codes(line.description)}
    snapshots = await bank_match.find_by_transfer_codes(db, store_id, codes) if codes else {}
    payments = {code: [snap] for code, snap in snapshots.items()}
    return matching.match_lines(lines, account_id=account_id, payments=payments, now=now), snapshots


async def decide_and_lock(db: AsyncSession, user: User, account_id: uuid.UUID, lines: list[BankLine],
                          now: datetime) -> list[Decision]:
    """Pass 1 on unlocked snapshots finds the payments involved; M5 locks their invoices (id ascending); pass 2
    recomputes on the locked snapshots (a payment may just have been confirmed by hand or cancelled). Returns the
    decisions in `transaction_time` order; nothing is confirmed yet."""
    store_id = user.store_id
    if not any(line.is_credit for line in lines):
        return []
    first, snapshots = await match_on_snapshots(db, store_id, account_id, lines, now)
    payment_ids = {d.payment_id for d in first if d.payment_id is not None}
    locked = await bank_match.lock_invoices_of(db, store_id, payment_ids) if payment_ids else {}
    fresh = {code: [locked.get(snap.payment_id, snap)] for code, snap in snapshots.items()}
    return matching.match_lines(lines, account_id=account_id, payments=fresh, now=now,
                                locked_payment_ids=set(locked))


async def confirm_all(db: AsyncSession, user: User, decisions: list[Decision], now: datetime) -> list[Decision]:
    """Every MATCHED / OVERPAID decision is confirmed through M5 in order (ADR 8.2); M5 locks the account. A payment
    that another bank transaction already settled (`uq_recon_payment_settled`) is never settled twice: the later
    decision becomes UNMATCHED / ALREADY_SETTLED instead of failing on the unique index."""
    final: list[Decision] = []
    for decision in decisions:
        if decision.confirm:
            outcome = await bank_match.confirm_by_bank_match(
                db, store_id=user.store_id, payment_id=decision.payment_id, actor_id=user.id, now=now)
            decision = matching.after_confirm(decision, outcome.status, outcome.confirmation_source)
        final.append(decision)
    return await _drop_double_settlement(db, user.store_id, final)


async def _drop_double_settlement(db: AsyncSession, store_id: uuid.UUID, decisions: list[Decision]) -> list[Decision]:
    """A MANUAL-confirmed payment may be named by a second bank transaction (a repeated transfer): its `MANUAL_CONFIRMED`
    / `OVERPAID` would clash with the first one on `uq_recon_payment_settled`. Only those two can: a PENDING payment
    has no settling result yet and is confirmed once, in order, by `confirm_all`."""
    ids = {d.payment_id for d in decisions
           if d.payment_id is not None and not d.confirm and d.result in matching.SETTLING_RESULTS}
    if not ids:
        return decisions
    taken = set((await db.execute(select(Reconciliation.payment_id).where(
        Reconciliation.store_id == store_id, Reconciliation.payment_id.in_(ids),
        Reconciliation.result.in_([r.value for r in matching.SETTLING_RESULTS])))).scalars().all())
    seen: set[uuid.UUID] = set()
    out: list[Decision] = []
    for d in decisions:
        if d.payment_id in ids and d.result in matching.SETTLING_RESULTS and not d.confirm:
            if d.payment_id in taken or d.payment_id in seen:
                d = Decision(d.key, MatchResult.UNMATCHED, Reason.ALREADY_SETTLED, d.payment_id, 0, d.actual_amount)
            else:
                seen.add(d.payment_id)
        out.append(d)
    return out


def processing_status_of(result: MatchResult) -> str:
    status = (ReconciliationProcessingStatus.RESOLVED if result in RESOLVED_RESULTS
              else ReconciliationProcessingStatus.UNHANDLED)
    return status.value


def reconciliation_values(store_id: uuid.UUID, decision: Decision, now: datetime) -> dict:
    """Column values of a NEW `reconciliations` row for a decision whose `key` is the bank transaction id."""
    return {"id": new_uuid7(), "store_id": store_id, "bank_transaction_id": decision.key,
            "payment_id": decision.payment_id, "reconciliation_time": now, "result": decision.result.value,
            "discrepancy_reason": decision.reason.value if decision.reason else None,
            "expected_amount": decision.expected_amount, "actual_amount": decision.actual_amount,
            "processing_status": processing_status_of(decision.result),
            "resolution_action": None, "resolution_note": None, "processed_by": None, "processed_at": None,
            "updated_at": None}

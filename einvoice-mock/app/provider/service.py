"""Provider role: receive, check (8A.4), store, number (via the tax authority role) and look up invoices."""
from __future__ import annotations

from datetime import datetime
from typing import Optional

from sqlalchemy import literal_column, select
from sqlalchemy.ext.asyncio import AsyncSession

from .. import faults
from ..db import utc_iso
from ..errors import MockError
from ..idempotency import find_replay, remember, request_hash
from ..models import Invoice, Registration, SeriesCounter
from ..runtime import Runtime
from ..tax_authority import ensure_up, issue_code, series_of
from .validation import TAX_CODE_RE, parse_moment, validate_adjustment_content, validate_sale_content
from .views import LABEL, issue_view

ISSUED_STATES = ("ISSUED", "ADJUSTED")


def invalid_content(fields: list[str]) -> MockError:
    return MockError(422, "INVALID_CONTENT", "Thiếu hoặc sai nội dung bắt buộc của hóa đơn", fields=fields)


async def require_registered(session: AsyncSession, store_tax_code: str) -> None:
    reg = await session.get(Registration, store_tax_code)
    if reg is None or reg.status != "ACCEPTED":
        raise MockError(422, "STORE_NOT_REGISTERED", "Cửa hàng chưa đăng ký sử dụng hóa đơn điện tử")


async def get_invoice(session: AsyncSession, provider_ref: str, store_tax_code: Optional[str] = None) -> Invoice:
    inv = await session.get(Invoice, provider_ref)
    if inv is None or (store_tax_code is not None and inv.store_tax_code != store_tax_code):
        raise MockError(404, "INVOICE_NOT_FOUND", "Không tìm thấy hóa đơn")
    return inv


async def assign_number(session: AsyncSession, inv: Invoice, now: datetime) -> None:
    """Number and fake authority code, increasing per store and series."""
    series = series_of(now)
    key = f"{inv.store_tax_code}:{series}"
    counter = await session.get(SeriesCounter, key)
    if counter is None:
        counter = SeriesCounter(key=key, last_number=0)
        session.add(counter)
    counter.last_number += 1
    inv.series, inv.number, inv.issued_at = series, counter.last_number, utc_iso(now)
    inv.tax_authority_code = issue_code(inv.provider_ref, inv.store_tax_code, series, inv.number, inv.total_amount)
    inv.status = "ISSUED"


async def _store_new(session: AsyncSession, rt: Runtime, profile: dict, body: dict, kind: str,
                     original: Optional[Invoice] = None, note: Optional[str] = None) -> Invoice:
    late = body.get("late_reason") or ("Bất khả kháng (mô phỏng)" if profile["force_majeure"] else None)
    inv = Invoice(
        provider_ref=rt.new_ref(), store_tax_code=body["store_tax_code"], kind=kind, status="RECEIVED",
        original_ref=original.provider_ref if original else None, received_at=rt.now_iso(),
        sold_at=utc_iso(parse_moment(body["sold_at"])), total_amount=body["total_amount"], late_reason=late,
        payload={**body, "reference_note": note} if note else dict(body))
    session.add(inv)
    if profile["issue_mode"] == "INSTANT":
        await assign_number(session, inv, rt.now())
    return inv


def _reference_line(prefix: str, original: Invoice) -> str:
    return f"{prefix} hóa đơn Mẫu số 1 ký hiệu {original.series} số {original.number} ngày {original.issued_at}"


async def handle_issue(session: AsyncSession, rt: Runtime, profile: dict, body: dict, _ref: None) -> tuple[int, dict]:
    problems = validate_sale_content(body)
    if problems:
        raise invalid_content(problems)
    await require_registered(session, body["store_tax_code"])
    if faults.should_reject(profile, rt.rng):
        raise MockError(422, "REJECTED_BY_FAULT_PROFILE", "Từ chối do dữ liệu (reject_rate, MÔ PHỎNG)")
    return 201, issue_view(await _store_new(session, rt, profile, body, "ORIGINAL"))


async def handle_adjust(session: AsyncSession, rt: Runtime, profile: dict, body: dict, ref: str) -> tuple[int, dict]:
    problems = validate_adjustment_content(body)
    if problems:
        raise invalid_content(problems)
    store = body["store_tax_code"]
    await require_registered(session, store)
    original = await get_invoice(session, ref, store)
    if original.status not in ISSUED_STATES or original.kind == "ADJUSTMENT":
        raise MockError(422, "ORIGINAL_NOT_ISSUED", "Hóa đơn gốc chưa được phát hành (ISSUED)")
    earlier = (await session.scalars(select(Invoice).where(
        Invoice.original_ref == ref, Invoice.kind == "ADJUSTMENT"))).all()
    remaining = original.total_amount + sum(a.total_amount for a in earlier)
    if -body["total_amount"] > remaining:
        raise MockError(422, "ADJUSTMENT_EXCEEDS_ORIGINAL", "Giá trị điều chỉnh vượt giá trị còn lại của hóa đơn gốc",
                        remaining_amount=remaining)
    if faults.should_reject(profile, rt.rng):
        raise MockError(422, "REJECTED_BY_FAULT_PROFILE", "Từ chối do dữ liệu (reject_rate, MÔ PHỎNG)")
    inv = await _store_new(session, rt, profile, body, "ADJUSTMENT", original, _reference_line("Điều chỉnh cho", original))
    original.status = "ADJUSTED"
    return 201, issue_view(inv)


async def handle_replace(session: AsyncSession, rt: Runtime, profile: dict, body: dict, ref: str) -> tuple[int, dict]:
    problems = validate_sale_content(body) + ([] if body.get("reason") else ["reason"])
    if problems:
        raise invalid_content(problems)
    await require_registered(session, body["store_tax_code"])
    original = await get_invoice(session, ref, body["store_tax_code"])
    if original.status != "ISSUED" or original.kind == "ADJUSTMENT":
        raise MockError(422, "ORIGINAL_NOT_ISSUED", "Hóa đơn gốc chưa được phát hành (ISSUED)")
    if faults.should_reject(profile, rt.rng):
        raise MockError(422, "REJECTED_BY_FAULT_PROFILE", "Từ chối do dữ liệu (reject_rate, MÔ PHỎNG)")
    inv = await _store_new(session, rt, profile, body, "REPLACEMENT", original, _reference_line("Thay thế cho", original))
    original.status = "REPLACED"
    return 201, issue_view(inv)


async def handle_error_notice(session: AsyncSession, rt: Runtime, profile: dict, body: dict, ref: str) -> tuple[int, dict]:
    if not isinstance(body, dict) or not all(isinstance(body.get(f), str) and body[f].strip()
                                             for f in ("store_tax_code", "reason")):
        raise invalid_content(["store_tax_code", "reason"])
    original = await get_invoice(session, ref, body["store_tax_code"])
    if original.status not in ISSUED_STATES:
        raise MockError(422, "ORIGINAL_NOT_ISSUED", "Hóa đơn gốc chưa được phát hành (ISSUED)")
    original.notices = [*original.notices, {"form": "04/SS-HĐĐT", "reason": body["reason"], "at": rt.now_iso()}]
    return 201, issue_view(original)


HANDLERS = {"issue": handle_issue, "adjust": handle_adjust, "replace": handle_replace,
            "error-notice": handle_error_notice}


async def execute_write(rt: Runtime, key: str, operation: str, ref: Optional[str], body: dict) -> tuple[int, dict]:
    """Pipeline shared by every write call: faults, idempotency replay, handler, remember the first answer."""
    async with rt.db.session_factory() as session:
        profile = await faults.load_profile(session)
    will_timeout = await faults.apply_pre_faults(profile, rt.now_iso(), rt.rng, rt.sleep)
    digest = request_hash(f"{operation}:{ref or ''}", body)
    async with rt.db.write_lock, rt.db.session_factory() as session:
        replay = await find_replay(session, key, digest)
        if replay is not None:
            return (200 if replay.status_code == 201 else replay.status_code), replay.response
        try:
            status, response = await HANDLERS[operation](session, rt, profile, body, ref)
        except MockError as err:
            if err.status_code != 422:
                raise
            await session.rollback()
            status, response = 422, err.body
        remember(session, key, digest, status, response)
        await session.commit()
    if will_timeout:
        await rt.sleep(profile["timeout_seconds"])  # processed and stored, but answered too late
    return status, response


async def close_day(rt: Runtime, store_tax_code: Optional[str]) -> dict:
    """End-of-day batch (ND254 Dieu 15.3): number every RECEIVED invoice in arrival order."""
    async with rt.db.session_factory() as session:
        profile = await faults.load_profile(session)
    ensure_up(profile, rt.now_iso())
    async with rt.db.write_lock, rt.db.session_factory() as session:
        # SQLite `rowid` grows with every insert: the exact arrival order, even inside one clock tick.
        stmt = select(Invoice).where(Invoice.status == "RECEIVED").order_by(literal_column("invoices.rowid"))
        if store_tax_code:
            stmt = stmt.where(Invoice.store_tax_code == store_tax_code)
        closed = (await session.scalars(stmt)).all()
        for inv in closed:
            await assign_number(session, inv, rt.now())
        await session.commit()
        return {"closed": len(closed), "provider_refs": [i.provider_ref for i in closed], "label": LABEL}


def valid_tax_code(value: object) -> bool:
    return isinstance(value, str) and TAX_CODE_RE.fullmatch(value) is not None

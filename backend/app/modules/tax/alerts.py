"""Push alerts for the tax warnings that need the owner to act (a background pass, not tied to one request).

The tax warnings are computed when a screen opens, so nothing fires at the moment a sale crosses a threshold. This pass
reads the same summary the app shows (`build_summary`), picks four warnings and writes one notification per owner and
per year or quarter. `dedupe_key` makes a repeated pass harmless, so the loop may run often and on several workers.

Only the warnings with something to do and a date to meet are pushed: the 80% mark of the exemption threshold, going
over it, the e-invoice registration deadline (near or missed) and a quarter turned negative by returns. Negative taxes,
a negative net revenue and the informational notes stay in the app, otherwise the owner mutes the channel.
"""
from __future__ import annotations

import asyncio
import logging
import uuid
from datetime import date, timedelta
from typing import Any, Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.db.models.tax import TaxProfile
from app.modules.notifications.service import notify
from app.modules.tax.service.summary import build_summary
from app.services.ledger import utcnow, vn_date

logger = logging.getLogger("postax.tax_alerts")

PERMISSION = "tax.manage"           # the owner side of the tax screens, never the sales staff
DEADLINE_SOON_DAYS = 14             # a registration deadline this close counts as "near"


def alerts_of(summary: dict[str, Any], today: date) -> list[tuple[str, str]]:
    """(event_type, dedupe_key) of the alerts a summary calls for. Pure, so it is tested without a database."""
    year = summary["tax_year"]
    by_code = {str(w["code"]): w for w in summary["warnings"]}
    found: list[tuple[str, str]] = []
    if "NEAR_EXEMPT_THRESHOLD" in by_code:
        found.append(("TAX_NEAR_EXEMPT", f"tax:near_exempt:{year}"))
    if "EXEMPT_THRESHOLD_EXCEEDED" in by_code:
        found.append(("TAX_EXEMPT_EXCEEDED", f"tax:exempt_exceeded:{year}"))
    if "EINVOICE_REGISTRATION_OVERDUE" in by_code:
        found.append(("TAX_EINVOICE_OVERDUE", f"tax:einvoice_overdue:{year}"))
    elif "EINVOICE_REGISTRATION_REQUIRED" in by_code:
        deadline = _deadline(by_code["EINVOICE_REGISTRATION_REQUIRED"])
        if deadline is not None and deadline - today <= timedelta(days=DEADLINE_SOON_DAYS):
            found.append(("TAX_EINVOICE_DUE_SOON", f"tax:einvoice_due_soon:{year}"))
    back = by_code.get("REVENUE_BACK_UNDER_EXEMPT")
    if back is not None:
        found.append(("TAX_REVENUE_BACK_UNDER", f"tax:back_under:{year}:q{back.get('quarter') or 0}"))
    return found


def _deadline(warning: dict[str, Any]) -> Optional[date]:
    raw = (warning.get("params") or {}).get("deadline")
    try:
        return date.fromisoformat(str(raw))
    except ValueError:
        return None


async def alert_store(db: AsyncSession, store_id: uuid.UUID, year: int, today: date) -> int:
    """Write the alerts of one store; returns the number of notifications created. Commits."""
    summary = await build_summary(db, store_id, year, today)
    created = 0
    for event_type, key in alerts_of(summary, today):
        created += await notify(db, store_id=store_id, event_type=event_type, entity_type="tax",
                                permission=PERMISSION, dedupe_key=key)
    await db.commit()
    return created


async def scan_once(session_factory: async_sessionmaker[AsyncSession], today: Optional[date] = None) -> int:
    """One pass over the stores that have a tax profile for the current year. A failing store never stops the others."""
    today = today or vn_date(utcnow())
    async with session_factory() as db:
        store_ids = list((await db.execute(
            select(TaxProfile.store_id).where(TaxProfile.tax_year == today.year))).scalars())
    created = 0
    for store_id in store_ids:
        try:
            async with session_factory() as db:
                created += await alert_store(db, store_id, today.year, today)
        except asyncio.CancelledError:
            raise
        except Exception:     # one store with bad data must not silence the rest; the next pass retries it
            logger.exception("tax alert pass failed for one store")
    return created


async def run_tax_alert_loop(session_factory: async_sessionmaker[AsyncSession], interval_seconds: float) -> None:
    while True:
        try:
            await scan_once(session_factory)
        except asyncio.CancelledError:
            raise
        except Exception:
            logger.exception("tax alert scan failed")
        await asyncio.sleep(interval_seconds)

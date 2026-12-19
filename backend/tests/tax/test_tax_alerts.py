"""Push alerts for tax warnings: which warnings are pushed (pure) and that a store is alerted once (database)."""
from __future__ import annotations

import uuid
from datetime import date

from sqlalchemy import select

from app.db.models.notification import Notification
from app.modules.tax.alerts import alert_store, alerts_of
from tests.tax.declaration_api_helpers import PERCENT, put_profile, seed_case_b
from tests.tax.source_helpers import shop_with_cash

TODAY = date(2026, 12, 19)


def _summary(*warnings: tuple[str, dict]) -> dict:
    return {"tax_year": 2026, "warnings": [
        {"code": code, "severity": "WARNING", "quarter": extra.get("quarter"), "params": extra.get("params", {})}
        for code, extra in warnings]}


def _without(text: str, parts: tuple[str, ...]) -> str:
    for part in parts:
        text = text.replace(part, "")
    return text


def _events(summary: dict) -> list[str]:
    return [event for event, _key in alerts_of(summary, TODAY)]


def test_the_four_warnings_that_need_action_are_pushed():
    assert _events(_summary(("NEAR_EXEMPT_THRESHOLD", {"quarter": 2}))) == ["TAX_NEAR_EXEMPT"]
    assert _events(_summary(("EXEMPT_THRESHOLD_EXCEEDED", {"quarter": 3}))) == ["TAX_EXEMPT_EXCEEDED"]
    assert _events(_summary(("EINVOICE_REGISTRATION_OVERDUE", {"params": {"deadline": "2026-10-30"}}))) == [
        "TAX_EINVOICE_OVERDUE"]
    assert _events(_summary(("REVENUE_BACK_UNDER_EXEMPT", {"quarter": 4}))) == ["TAX_REVENUE_BACK_UNDER"]


def test_a_registration_deadline_is_pushed_only_when_it_is_close():
    close = _summary(("EINVOICE_REGISTRATION_REQUIRED", {"params": {"deadline": "2026-12-31"}}))
    far = _summary(("EINVOICE_REGISTRATION_REQUIRED", {"params": {"deadline": "2027-02-28"}}))
    broken = _summary(("EINVOICE_REGISTRATION_REQUIRED", {"params": {"deadline": "not a date"}}))

    assert _events(close) == ["TAX_EINVOICE_DUE_SOON"]
    assert _events(far) == [] and _events(broken) == []


def test_overdue_replaces_the_due_soon_alert():
    both = _summary(("EINVOICE_REGISTRATION_REQUIRED", {"params": {"deadline": "2026-12-31"}}),
                    ("EINVOICE_REGISTRATION_OVERDUE", {"params": {"deadline": "2026-10-30"}}))

    assert _events(both) == ["TAX_EINVOICE_OVERDUE"]


def test_negative_taxes_and_notes_stay_in_the_app():
    quiet = _summary(("NEGATIVE_QUARTER_VAT", {"quarter": 4}), ("NEGATIVE_QUARTER_PIT", {"quarter": 4}),
                     ("NEGATIVE_NET_REVENUE", {"quarter": 4}), ("YEAR_WITHIN_EXEMPT", {"quarter": 4}))

    assert alerts_of(quiet, TODAY) == []


def test_each_alert_has_its_own_key_per_year_so_a_new_year_alerts_again():
    first = dict(alerts_of(_summary(("EXEMPT_THRESHOLD_EXCEEDED", {"quarter": 3})), TODAY))
    next_year = dict(alerts_of({**_summary(("EXEMPT_THRESHOLD_EXCEEDED", {"quarter": 3})), "tax_year": 2027}, TODAY))

    assert set(first.values()).isdisjoint(next_year.values())


async def test_a_store_over_the_threshold_is_alerted_once(client, db_session):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)                      # Q2 passes 80% and Q3 passes 1 billion
    store_id = uuid.UUID(shop["store_id"])
    await db_session.rollback()

    first = await alert_store(db_session, store_id, 2026, TODAY)
    again = await alert_store(db_session, store_id, 2026, TODAY)
    rows = (await db_session.execute(select(Notification).where(Notification.store_id == store_id))).scalars().all()
    events = {row.event_type for row in rows}

    assert first >= 1 and again == 0                     # the second pass finds every key already used
    assert "TAX_EXEMPT_EXCEEDED" in events
    assert all(row.entity_type == "tax" for row in rows)
    fixed = ("1 tỷ", "80%")                              # the only numbers the texts may hold: the legal threshold
    assert all(not any(ch.isdigit() for ch in _without(row.body, fixed)) for row in rows)   # no figure of the store

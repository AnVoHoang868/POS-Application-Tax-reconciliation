"""Helpers for the S5 declaration API tests: a fixed server clock, golden-case data built through the real APIs,
and thin wrappers over the declaration endpoints."""
from __future__ import annotations

from datetime import datetime, timezone

import pytest

import app.modules.tax.api.controller as tax_controller
from tests.m3_helpers import create_account
from tests.tax.declaration_helpers import PERCENT, PROFIT
from tests.tax.source_helpers import make_category, make_product, sell_at, spend, vn

DECL = "/api/v1/tax/declarations"
PROFILE = "/api/v1/tax/profiles/{}"
UNIT = 100_000_000                                  # price of one unit; every revenue figure is a multiple of it
DEC_15 = datetime(2026, 12, 15, 5, 0, tzinfo=timezone.utc)      # Q1..Q3 2026 ended, Q4 not
JAN_10 = datetime(2027, 1, 10, 5, 0, tzinfo=timezone.utc)       # 2026 ended


def freeze_clock(monkeypatch, moment: datetime) -> None:
    """The controller reads the clock once per request through `utcnow`; services receive the value."""
    monkeypatch.setattr(tax_controller, "utcnow", lambda: moment)


@pytest.fixture(autouse=True)
def clock(monkeypatch):
    freeze_clock(monkeypatch, DEC_15)


def body(period_type: str = "QUARTER", period_no: int = 0, year: int = 2026, **manual) -> dict:
    out = {"tax_year": year, "period_type": period_type, "period_no": period_no}
    if manual:
        out["manual_inputs"] = manual
    return out


def quarter(no: int, year: int = 2026) -> dict:
    return body("QUARTER", no, year)


async def put_profile(client, shop: dict, payload: dict = PERCENT, year: int = 2026):
    res = await client.put(PROFILE.format(year), headers=shop["admin"], json={**payload, "prior_year_revenue": 0})
    assert res.status_code == 200, res.text


async def sell_units(client, shop: dict, product: dict, month: int, units: int, day: int = 15):
    return await sell_at(client, shop, product, vn(month, day), quantity=str(units))


async def seed_case_b(client, shop: dict) -> dict:
    """Golden case B (percent method): Q1 400, Q2 500, Q3 600, Q4 500 million."""
    product = await make_product(client, shop["admin"], price=UNIT, stock="40")
    for month, units in ((2, 4), (5, 5), (8, 6), (11, 5)):
        await sell_units(client, shop, product, month, units)
    return product


async def seed_case_d(client, shop: dict, *, paid_cash_expense: bool = False) -> None:
    """Golden case D (profit based): revenue 900/700/800/600 million, COGS 2,000 million, group D expense 400 million.
    Cost per unit is set through `purchase_price` (Q1+Q2 at 100M, Q3 at 50M, Q4 at 0), expense paid from a bank
    account so that it is deductible (cash of 5M or more is not)."""
    full = await make_product(client, shop["admin"], price=UNIT, stock="40", purchase_price=100_000_000)
    half = await make_product(client, shop["admin"], price=UNIT, stock="40", purchase_price=50_000_000)
    free = await make_product(client, shop["admin"], price=UNIT, stock="40")
    for month, units, product in ((2, 9, full), (5, 7, full), (8, 8, half), (11, 6, free)):
        await sell_units(client, shop, product, month, units)
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=600_000_000)
    category = await make_category(client, shop)
    await spend(client, shop, category, 400_000_000, account=None if paid_cash_expense else bank, when=vn(6, 1),
                group="D")


async def preview(client, headers: dict, payload: dict):
    return await client.post(f"{DECL}/preview", headers=headers, json=payload)


async def create(client, headers: dict, payload: dict):
    return await client.post(DECL, headers=headers, json=payload)


async def finalize(client, headers: dict, declaration_id: str, inputs_hash: str):
    return await client.post(f"{DECL}/{declaration_id}/finalize", headers=headers, json={"inputs_hash": inputs_hash})


async def draft_and_finalize(client, shop: dict, payload: dict) -> dict:
    """Preview, create the DRAFT and finalize with the previewed hash; returns the finalized detail."""
    seen = await preview(client, shop["admin"], payload)
    assert seen.status_code == 200, seen.text
    made = await create(client, shop["admin"], payload)
    assert made.status_code in (200, 201), made.text
    assert made.json()["inputs_hash"] == seen.json()["inputs_hash"]
    done = await finalize(client, shop["admin"], made.json()["id"], seen.json()["inputs_hash"])
    assert done.status_code == 200, done.text
    return done.json()


__all__ = ["PERCENT", "PROFIT", "DECL", "UNIT", "DEC_15", "JAN_10", "freeze_clock", "clock", "body", "quarter",
           "put_profile", "sell_units", "seed_case_b", "seed_case_d", "preview", "create", "finalize",
           "draft_and_finalize"]

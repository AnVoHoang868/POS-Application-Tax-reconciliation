"""S5 (security M3): M9 `POST /expenses` dated into a closed tax quarter and `POST /expenses/{id}/void` of an expense of
a closed quarter are 409 TAX_PERIOD_FINALIZED. A DRAFT does not lock, a DRAFT amendment reopens, other quarters, other
stores and other-income slips are untouched, and a replay of an already created slip still answers 200.

Expense times are relative to the real clock (the M9 time window is anchored on it), so the quarter under test is
computed from "yesterday" in Vietnam time."""
import uuid
from datetime import datetime, timedelta, timezone

import pytest

from app.modules.tax.engine.periods import VN_TZ, quarter_of
from tests.helpers import db_execute
from tests.tax.declaration_helpers import insert_declaration
from tests.tax.source_helpers import EXPENSES, make_category, shop_with_cash

DOC = {"document_type": "HOA_DON", "document_ref": "HD-1", "pit_expense_group": "D"}


def _yesterday() -> datetime:
    return datetime.now(timezone.utc) - timedelta(days=1)


def _quarter_of(moment: datetime) -> tuple[int, int]:
    local = moment.astimezone(VN_TZ)
    return local.year, quarter_of(local.date())


def _body(category: dict, account: dict, when: datetime, **extra) -> dict:
    return {"id": str(uuid.uuid4()), "category_id": category["id"], "account_id": account["id"], "amount": 100_000,
            "expense_time": when.isoformat(), **extra}


async def _post(client, shop: dict, payload: dict):
    return await client.post(EXPENSES, headers=shop["admin"], json=payload)


async def _rows(expense_id: str) -> int:
    expenses = (await db_execute("SELECT count(*) FROM expenses WHERE id = :i", i=expense_id))[0][0]
    entries = (await db_execute("SELECT count(*) FROM account_transactions WHERE ref_id = :i", i=expense_id))[0][0]
    return expenses + entries


async def _lock_yesterday(shop: dict, status: str = "FINALIZED", **kwargs) -> str:
    year, no = _quarter_of(_yesterday())
    return await insert_declaration(shop, status=status, period_no=no, year=year, **kwargs)


@pytest.mark.parametrize("status", ["FINALIZED", "SUBMITTED"])
async def test_create_dated_into_closed_quarter_is_blocked(client, status):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    await _lock_yesterday(shop, status)
    payload = _body(category, shop["cash"], _yesterday())

    res = await _post(client, shop, payload)

    year, no = _quarter_of(_yesterday())
    assert res.status_code == 409 and res.json()["code"] == "TAX_PERIOD_FINALIZED", res.text
    assert res.json()["details"] == {"tax_year": year, "quarter": no}
    assert await _rows(payload["id"]) == 0                                 # no slip, no ledger entry


async def test_draft_does_not_lock_and_draft_amendment_reopens(client):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    original = await _lock_yesterday(shop, "FINALIZED")
    assert (await _post(client, shop, _body(category, shop["cash"], _yesterday()))).status_code == 409

    await _lock_yesterday(shop, "DRAFT", amendment_no=1, supersedes_id=original)
    reopened = await _post(client, shop, _body(category, shop["cash"], _yesterday()))

    assert reopened.status_code == 201, reopened.text
    other = await shop_with_cash(client)
    await _lock_yesterday(other, "DRAFT")
    assert (await _post(client, other, _body(await make_category(client, other), other["cash"], _yesterday()))
            ).status_code == 201


async def test_other_store_other_income_other_quarter_and_other_year_are_not_blocked(client):
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    category = await make_category(client, shop)
    income = await make_category(client, shop, type_="OTHER_INCOME")
    year, no = _quarter_of(_yesterday())
    await _lock_yesterday(other, "FINALIZED")                              # someone else's quarter
    await insert_declaration(shop, status="FINALIZED", period_no=no % 4 + 1, year=year)       # another quarter
    await insert_declaration(shop, status="FINALIZED", period_no=no, year=year - 1)           # same quarter, last year
    await insert_declaration(shop, status="FINALIZED", period_type="ANNUAL_SETTLEMENT", period_no=0, year=year + 1)
    mine = await _post(client, shop, _body(category, shop["cash"], _yesterday()))
    await _lock_yesterday(shop, "FINALIZED")
    income_slip = await _post(client, shop, _body(income, shop["cash"], _yesterday()))
    locked = await _post(client, shop, _body(category, shop["cash"], _yesterday()))

    assert mine.status_code == 201, mine.text                              # none of the closed periods is this one
    assert income_slip.status_code == 201                                  # other income is not part of a declaration
    assert locked.status_code == 409 and locked.json()["code"] == "TAX_PERIOD_FINALIZED"


async def test_replay_of_an_existing_slip_still_returns_200_after_the_quarter_closes(client):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    payload = _body(category, shop["cash"], _yesterday(), **DOC)
    assert (await _post(client, shop, payload)).status_code == 201
    await _lock_yesterday(shop, "FINALIZED")

    replay = await _post(client, shop, payload)
    changed = await _post(client, shop, {**payload, "amount": 200_000})

    assert replay.status_code == 200 and replay.json()["id"] == payload["id"]
    assert changed.status_code == 409 and changed.json()["code"] == "DUPLICATE_REQUEST"


@pytest.mark.parametrize("status", ["FINALIZED", "SUBMITTED"])
async def test_void_of_closed_quarter_expense_is_blocked(client, status):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    created = await _post(client, shop, _body(category, shop["cash"], _yesterday(), **DOC))
    assert created.status_code == 201
    expense_id = created.json()["id"]
    await _lock_yesterday(shop, status)
    entries_before = await _rows(expense_id)

    res = await client.post(f"{EXPENSES}/{expense_id}/void", headers=shop["admin"], json={"reason": "Nhập nhầm"})

    assert res.status_code == 409 and res.json()["code"] == "TAX_PERIOD_FINALIZED", res.text
    assert (await db_execute("SELECT status FROM expenses WHERE id = :i", i=expense_id))[0][0] == "ACTIVE"
    assert await _rows(expense_id) == entries_before                       # no reversing ledger entry


async def test_void_reopens_with_draft_amendment_and_other_cases(client):
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    category = await make_category(client, shop)
    income = await make_category(client, shop, type_="OTHER_INCOME")
    expense = (await _post(client, shop, _body(category, shop["cash"], _yesterday(), **DOC))).json()
    income_slip = (await _post(client, shop, _body(income, shop["cash"], _yesterday()))).json()
    voided = (await _post(client, shop, _body(category, shop["cash"], _yesterday(), **DOC))).json()
    await client.post(f"{EXPENSES}/{voided['id']}/void", headers=shop["admin"], json={"reason": "Nhập nhầm"})
    original = await _lock_yesterday(shop, "FINALIZED")
    void = f"{EXPENSES}/{{}}/void"

    already = await client.post(void.format(voided["id"]), headers=shop["admin"], json={"reason": "Lần hai"})
    income_void = await client.post(void.format(income_slip["id"]), headers=shop["admin"], json={"reason": "Nhập nhầm"})
    cross = await client.post(void.format(expense["id"]), headers=other["admin"], json={"reason": "Nhập nhầm"})
    blocked = await client.post(void.format(expense["id"]), headers=shop["admin"], json={"reason": "Nhập nhầm"})
    await _lock_yesterday(shop, "DRAFT", amendment_no=1, supersedes_id=original)
    reopened = await client.post(void.format(expense["id"]), headers=shop["admin"], json={"reason": "Nhập nhầm"})

    assert already.status_code == 409 and already.json()["code"] == "EXPENSE_ALREADY_VOIDED"
    assert income_void.status_code == 200                                  # other income is not part of the declaration
    assert cross.status_code == 404 and cross.json()["code"] == "NOT_FOUND"
    assert blocked.status_code == 409 and blocked.json()["code"] == "TAX_PERIOD_FINALIZED"
    assert reopened.status_code == 200 and reopened.json()["status"] == "VOIDED"


def test_period_lock_error_code_stays_in_sync_with_tax_error_code():
    """`services/tax_period_lock.py` cannot import the tax package (cycle), so the code is repeated: keep them equal."""
    from app.modules.tax.service.codes import TaxErrorCode
    from app.services.tax_period_lock import TAX_PERIOD_FINALIZED

    assert TAX_PERIOD_FINALIZED == TaxErrorCode.TAX_PERIOD_FINALIZED

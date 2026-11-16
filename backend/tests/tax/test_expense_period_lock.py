"""L-1 (security): PUT /tax/expenses/{id}/document khi `expense_time` thuộc kỳ đã có tờ khai chốt -> 409 TAX_PERIOD_FINALIZED.

Quý bị khóa khi bản mới nhất của tờ khai quý đó hoặc của tờ khai năm đang FINALIZED/SUBMITTED; DRAFT không khóa;
bản khai bổ sung DRAFT mở lại kỳ. Tờ khai của cửa hàng khác không ảnh hưởng.
"""
import uuid

import pytest

from tests.helpers import db_execute
from tests.tax.declaration_helpers import insert_declaration
from tests.tax.source_helpers import make_category, shop_with_cash, spend, vn

DOC = "/api/v1/tax/expenses/{}/document"
NEW_DOC = {"document_type": "HOA_DON", "document_ref": "HD-NEW", "pit_expense_group": "E"}


async def _expense(client, shop, month: int, day: int = 10, year: int = 2026):
    category = await make_category(client, shop)
    return await spend(client, shop, category, 100_000, when=vn(month, day, year=year))


async def _put(client, shop, expense):
    return await client.put(DOC.format(expense["id"]), headers=shop["admin"], json=NEW_DOC)


async def _stored_group(expense_id: str) -> str:
    return (await db_execute("SELECT pit_expense_group FROM expenses WHERE id = :i", i=expense_id))[0][0]


@pytest.mark.parametrize("status", ["FINALIZED", "SUBMITTED"])
async def test_closed_quarter_blocks_document_change(client, status):
    shop = await shop_with_cash(client)
    expense = await _expense(client, shop, 2)
    await insert_declaration(shop, status=status, period_no=1)

    res = await _put(client, shop, expense)

    assert res.status_code == 409 and res.json()["code"] == "TAX_PERIOD_FINALIZED"
    assert res.json()["details"] == {"tax_year": 2026, "quarter": 1}
    assert await _stored_group(expense["id"]) == "D"                       # không đổi
    audits = await db_execute("SELECT count(*) FROM audit_logs WHERE target_id = :i AND action_type = "
                              "'SET_TAX_DOCUMENT'", i=expense["id"])
    assert audits[0][0] == 0


async def test_other_quarter_and_other_year_stay_open(client):
    shop = await shop_with_cash(client)
    q1, q2, last_year = (await _expense(client, shop, 2), await _expense(client, shop, 5),
                         await _expense(client, shop, 11, year=2025))
    await insert_declaration(shop, status="FINALIZED", period_no=1)

    assert (await _put(client, shop, q1)).status_code == 409
    assert (await _put(client, shop, q2)).status_code == 200
    assert (await _put(client, shop, last_year)).status_code == 200
    assert await _stored_group(q2["id"]) == "E"


async def test_boundary_uses_vietnam_time(client):
    shop = await shop_with_cash(client)
    q1_late = await _expense(client, shop, 3, 31)           # 12:00 VN ngày 31/3: vẫn Q1
    await db_execute("UPDATE expenses SET expense_time = :t WHERE id = :i", t=vn(3, 31, 23, 59, 59), i=q1_late["id"])
    q2_early = await _expense(client, shop, 4, 1)
    await db_execute("UPDATE expenses SET expense_time = :t WHERE id = :i", t=vn(4, 1, 0, 0, 1), i=q2_early["id"])
    await insert_declaration(shop, status="FINALIZED", period_no=1)

    assert (await _put(client, shop, q1_late)).status_code == 409
    assert (await _put(client, shop, q2_early)).status_code == 200


async def test_draft_does_not_lock(client):
    shop = await shop_with_cash(client)
    expense = await _expense(client, shop, 2)
    await insert_declaration(shop, status="DRAFT", period_no=1)

    assert (await _put(client, shop, expense)).status_code == 200


async def test_draft_amendment_reopens_the_period(client):
    shop = await shop_with_cash(client)
    expense = await _expense(client, shop, 2)
    original = await insert_declaration(shop, status="FINALIZED", period_no=1)
    assert (await _put(client, shop, expense)).status_code == 409

    await insert_declaration(shop, status="DRAFT", period_no=1, amendment_no=1, supersedes_id=original)
    reopened = await _put(client, shop, expense)

    assert reopened.status_code == 200 and await _stored_group(expense["id"]) == "E"


async def test_finalized_amendment_locks_again(client):
    shop = await shop_with_cash(client)
    expense = await _expense(client, shop, 2)
    original = await insert_declaration(shop, status="SUBMITTED", period_no=1)
    await insert_declaration(shop, status="FINALIZED", period_no=1, amendment_no=1, supersedes_id=original)

    assert (await _put(client, shop, expense)).status_code == 409


@pytest.mark.parametrize("period_type", ["ANNUAL_SETTLEMENT", "ANNUAL_NOTICE"])
async def test_annual_declaration_locks_every_quarter_of_that_year(client, period_type):
    shop = await shop_with_cash(client)
    expenses = [await _expense(client, shop, month) for month in (1, 6, 12)]
    await insert_declaration(shop, status="FINALIZED", period_type=period_type, period_no=0)

    assert [(await _put(client, shop, e)).status_code for e in expenses] == [409, 409, 409]


async def test_other_store_declaration_does_not_lock_and_cross_store_is_404(client):
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    mine = await _expense(client, shop, 2)
    theirs = await _expense(client, other, 2)
    await insert_declaration(other, status="FINALIZED", period_no=1)

    assert (await _put(client, shop, mine)).status_code == 200            # kỳ của cửa hàng kia không khóa tôi
    cross = await _put(client, shop, theirs)                              # phiếu của cửa hàng kia: 404, không lộ 409
    assert cross.status_code == 404 and cross.json()["code"] == "NOT_FOUND"
    missing = await client.put(DOC.format(uuid.uuid4()), headers=shop["admin"], json=NEW_DOC)
    assert missing.status_code == 404

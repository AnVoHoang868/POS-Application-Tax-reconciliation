"""Sửa theo QA M9: ngày cực đoan không 500, expense_time chỉ chuỗi ISO, CR/CRLF trong ô nhiều dòng."""
import uuid
from datetime import date

import pytest

from app.services.ledger import vn_day_start_utc, vn_next_day_start_utc
from tests.expenses.m9_helpers import CASHBOOK, CATS, EXP, Shop, uid


def test_vn_day_helpers_saturate_instead_of_overflow():
    assert vn_day_start_utc(date.min).year == 1 and vn_day_start_utc(date.max).year == 9999
    assert vn_next_day_start_utc(date.max).year == 9999
    assert vn_next_day_start_utc(date(2026, 10, 31)).isoformat().startswith("2026-10-31T17:00")


@pytest.mark.asyncio
async def test_extreme_dates_return_200_or_400_never_500(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(1_000)
    for params in ({"from": "0001-01-01", "to": "0001-01-01"}, {"from": "9999-12-31", "to": "9999-12-31"},
                   {"from": "0001-01-01", "to": "0001-06-01"}, {"from": "9999-01-01", "to": "9999-12-31"}):
        res = await client.get(f"{CASHBOOK}/report", headers=shop.admin, params=params)
        assert res.status_code == 200, (params, res.text[:200])
    for params in ({"from": "0001-01-01"}, {"to": "9999-12-31"}, {"from": "0001-01-01", "to": "9999-12-31"}):
        assert (await client.get(EXP, headers=shop.admin, params=params)).status_code == 200, params
        res = await client.get(f"/api/v1/accounts/{acc['id']}/transactions", headers=shop.admin, params=params)
        assert res.status_code == 200, params
    full = await client.get(f"/api/v1/accounts/{acc['id']}/transactions", headers=shop.admin,
                            params={"from": "0001-01-01", "to": "9999-12-31"})
    assert full.json()["total"] == 1  # bộ lọc rộng nhất vẫn thấy dòng OPENING
    tiny = await client.get(f"/api/v1/accounts/{acc['id']}/transactions", headers=shop.admin,
                            params={"from": "0001-01-01", "to": "0001-01-01"})
    assert tiny.json()["total"] == 0


@pytest.mark.asyncio
@pytest.mark.parametrize("value", [12345, 0, 1.5, True, "12345", "1700000000", [], {}, "abc", "2026-10-28"])
async def test_expense_time_accepts_only_iso_datetime_strings(client, value):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100), await shop.category()
    res = await client.post(EXP, headers=shop.admin, json={
        "id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 1, "expense_time": value})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", value


@pytest.mark.asyncio
async def test_description_crlf_and_cr_are_normalized_to_lf(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100), await shop.category()
    res, _ = await shop.expense(cat, acc, 1, description="dòng 1\r\ndòng 2\rdòng 3\ndòng 4")
    assert res.json()["description"] == "dòng 1\ndòng 2\ndòng 3\ndòng 4"
    # idempotent: CRLF và LF cùng nội dung sau chuẩn hóa
    body = {"id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 1, "description": "a\r\nb"}
    assert (await client.post(EXP, headers=shop.admin, json=body)).status_code == 201
    assert (await client.post(EXP, headers=shop.admin, json={**body, "description": "a\nb"})).status_code == 200
    # tên và người nhận vẫn không cho xuống dòng / CR; tab vẫn bị từ chối
    for field in ("recipient_name",):
        assert (await client.post(EXP, headers=shop.admin, json={**body, "id": uid(), field: "a\r\nb"})).status_code == 400
    assert (await client.post(CATS, headers=shop.admin, json={
        "name": "a\r\nb", "type": "EXPENSE", "is_tax_deductible": True})).status_code == 400
    assert (await client.post(EXP, headers=shop.admin, json={**body, "id": uid(), "description": "a\tb"})).status_code == 400
    assert (await client.post(EXP, headers=shop.admin, json={**body, "id": uid(), "description": "a\x00b"})).status_code == 400


@pytest.mark.asyncio
async def test_transfer_note_crlf_normalized(client):
    shop = await Shop.create(client, roles=False)
    a, b = await shop.account(100), await shop.account(0)
    res = await client.post("/api/v1/accounts/transfer", headers=shop.admin, json={
        "id": str(uuid.uuid4()), "from_account_id": a["id"], "to_account_id": b["id"], "amount": 1,
        "note": "x\r\ny"})
    assert res.status_code == 201 and res.json()["transactions"][0]["note"] == "x\ny"

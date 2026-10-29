"""SEC-M9-03/04/05: kiểu và miền tiền, ký tự điều khiển, gói chỉ đọc cho các API ghi của tài khoản."""
import uuid

import pytest

from app.core.limits import MAX_MONEY_VND
from tests.helpers import db_execute, register_store

API = "/api/v1/accounts"


async def _acc(client, h, opening=0, **kw):
    res = await client.post(API, headers=h, json={"name": f"A{uuid.uuid4().hex[:6]}", "account_type": "CASH",
                                                  "opening_balance": opening, **kw})
    assert res.status_code == 201, res.text
    return res.json()


def _t(src, dst, amount):
    return {"id": str(uuid.uuid4()), "from_account_id": src["id"], "to_account_id": dst["id"], "amount": amount}


@pytest.mark.asyncio
@pytest.mark.parametrize("amount", [True, "100", 1.0, 100.5, None, 0, -1, MAX_MONEY_VND + 1, 10 ** 20, 9 * 10 ** 18])
async def test_transfer_amount_type_and_range(client, amount):
    o = await register_store(client)
    h = o["headers"]
    src, dst = await _acc(client, h, 1_000, allow_negative=True), await _acc(client, h)
    res = await client.post(f"{API}/transfer", headers=h, json=_t(src, dst, amount))
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", amount  # không bao giờ 500
    assert int((await db_execute("SELECT current_balance FROM accounts WHERE id = :i", i=src["id"]))[0][0]) == 1_000


@pytest.mark.asyncio
async def test_transfer_amount_boundaries_accepted(client):
    o = await register_store(client)
    h = o["headers"]
    src, dst = await _acc(client, h, MAX_MONEY_VND), await _acc(client, h)
    assert (await client.post(f"{API}/transfer", headers=h, json=_t(src, dst, 1))).status_code == 201
    assert (await client.post(f"{API}/transfer", headers=h, json=_t(src, dst, MAX_MONEY_VND - 1))).status_code == 201


@pytest.mark.asyncio
@pytest.mark.parametrize("value", [True, "5", 5.0, -1, MAX_MONEY_VND + 1, 10 ** 20])
async def test_opening_balance_and_actual_balance_strict(client, value):
    o = await register_store(client)
    h = o["headers"]
    res = await client.post(API, headers=h, json={"name": "Z", "account_type": "CASH", "opening_balance": value})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    acc = await _acc(client, h, 10)
    adj = await client.post(f"{API}/{acc['id']}/adjust", headers=h, json={
        "id": str(uuid.uuid4()), "actual_balance": value, "reason": "kiểm tiền"})
    assert adj.status_code == 400 and adj.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_money_bounds_accept_max_and_zero(client):
    o = await register_store(client)
    h = o["headers"]
    acc = await _acc(client, h, MAX_MONEY_VND)
    adj = await client.post(f"{API}/{acc['id']}/adjust", headers=h, json={
        "id": str(uuid.uuid4()), "actual_balance": 0, "reason": "về không"})
    assert adj.status_code == 201 and adj.json()["balance_after"] == 0


@pytest.mark.asyncio
async def test_write_schemas_forbid_unknown_fields_and_strict_bool(client):
    o = await register_store(client)
    h = o["headers"]
    acc = await _acc(client, h, 10)
    other = await _acc(client, h)
    assert (await client.post(API, headers=h, json={"name": "Q", "store_id": o["store_id"]})).status_code == 400
    assert (await client.post(API, headers=h, json={"name": "Q", "allow_negative": "true"})).status_code == 400
    assert (await client.patch(f"{API}/{acc['id']}", headers=h, json={"current_balance": 5})).status_code == 400
    assert (await client.post(f"{API}/{acc['id']}/adjust", headers=h, json={
        "id": str(uuid.uuid4()), "actual_balance": 1, "reason": "abc", "x": 1})).status_code == 400
    assert (await client.post(f"{API}/transfer", headers=h, json={**_t(acc, other, 1), "balance_after": 1})).status_code == 400
    # các trường app Android gửi vẫn hợp lệ
    ok = await client.post(API, headers=h, json={
        "name": "Ngân hàng", "account_type": "BANK", "opening_balance": 0, "is_default": False, "allow_negative": False,
        "bank_code": "VCB", "bank_name": "Vietcombank", "account_number": f"8{uuid.uuid4().int % 10**9}",
        "account_holder": "NGUYEN VAN A", "branch": "HN"})
    assert ok.status_code == 201, ok.text
    assert (await client.patch(f"{API}/{acc['id']}", headers=h, json={"name": "Đổi tên", "status": "INACTIVE",
                                                                      "is_default": None})).status_code == 200


@pytest.mark.asyncio
@pytest.mark.parametrize("bad", ["a\x00b", "a\tb", "a​b", "a‮b", "a﻿b", "a⁦b", "x\u0007"])
async def test_account_text_rejects_control_and_bidi_characters(client, bad):
    o = await register_store(client)
    h = o["headers"]
    res = await client.post(API, headers=h, json={"name": bad, "account_type": "CASH"})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    acc = await _acc(client, h, 10)
    other = await _acc(client, h)
    assert (await client.post(f"{API}/{acc['id']}/adjust", headers=h, json={
        "id": str(uuid.uuid4()), "actual_balance": 1, "reason": bad + "xx"})).status_code == 400
    assert (await client.post(f"{API}/transfer", headers=h, json={**_t(acc, other, 1), "note": bad})).status_code == 400


@pytest.mark.asyncio
async def test_transfer_note_allows_newline(client):
    o = await register_store(client)
    h = o["headers"]
    src, dst = await _acc(client, h, 100), await _acc(client, h)
    res = await client.post(f"{API}/transfer", headers=h, json={**_t(src, dst, 1), "note": "dòng 1\ndòng 2"})
    assert res.status_code == 201 and res.json()["transactions"][0]["note"] == "dòng 1\ndòng 2"


@pytest.mark.asyncio
async def test_account_write_endpoints_blocked_when_subscription_expired(client, monkeypatch):
    from app.core.config import settings
    from tests.helpers import ready_staff
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    o = await register_store(client)
    h = o["headers"]
    a, b = await _acc(client, h, 100), await _acc(client, h)
    staff = (await ready_staff(client, h, "STAFF", "ro"))["headers"]
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=o["store_id"])
    calls = [
        client.post(API, headers=h, json={"name": "N", "account_type": "CASH"}),
        client.patch(f"{API}/{a['id']}", headers=h, json={"name": "Đổi"}),
        client.post(f"{API}/{a['id']}/close", headers=h),
        client.post(f"{API}/{a['id']}/adjust", headers=h, json={"id": str(uuid.uuid4()), "actual_balance": 1, "reason": "abc"}),
        client.post(f"{API}/transfer", headers=h, json=_t(a, b, 1)),
        client.post(f"{API}/transfer", headers=h, json={}),  # 403 gói thắng 400 thân
    ]
    for call in calls:
        r = await call
        assert r.status_code == 403 and r.json()["code"] == "SUBSCRIPTION_READ_ONLY"
    # quyền kiểm trước gói
    assert (await client.post(f"{API}/transfer", headers=staff, json=_t(a, b, 1))).json()["code"] == "PERMISSION_DENIED"
    # đọc vẫn được
    assert (await client.get(API, headers=h)).status_code == 200
    assert (await client.get(f"{API}/{a['id']}/transactions", headers=h)).status_code == 200

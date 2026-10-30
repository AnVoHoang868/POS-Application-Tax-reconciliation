"""M9 báo cáo sổ quỹ: E9 (ADR-M9-0001 mục 8, D-04, D-07)."""
import uuid
from datetime import date, datetime, timedelta, timezone

import pytest

from tests.expenses.m9_helpers import (
    ACCOUNTS, CASHBOOK, EXP, Shop, balance, freeze_now, uid, utc,
)
from tests.helpers import db_execute

REPORT = f"{CASHBOOK}/report"
VN = timezone(timedelta(hours=7))


async def raw_ledger(store_id: str, account_id: str, at: datetime, signed: int, txn_type: str = "ADJUSTMENT",
                     ref_type: str | None = None, ref_id: str | None = None) -> str:
    """Chèn một dòng sổ cái ở thời điểm tùy ý (để dựng ranh giới ngày) và giữ current_balance khớp."""
    rid = uid()
    await db_execute(
        "INSERT INTO account_transactions (id, store_id, account_id, txn_type, signed_amount, balance_after, "
        "ref_type, ref_id, occurred_at) VALUES (:id, :s, :a, :t, :amt, 0, :rt, :ri, :at)",
        id=rid, s=store_id, a=account_id, t=txn_type, amt=signed, rt=ref_type, ri=ref_id, at=at)
    await db_execute("UPDATE accounts SET current_balance = current_balance + :amt WHERE id = :a",
                     amt=signed, a=account_id)
    return rid


async def report(client, headers, **params):
    return await client.get(REPORT, headers=headers, params=params)


def vn_today() -> date:
    return datetime.now(timezone.utc).astimezone(VN).date()


@pytest.mark.asyncio
async def test_report_identity_with_real_flows_and_closing_equals_current_balance(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(5_000_000)
    other = await shop.account(0)
    chi, thu = await shop.category("c", "EXPENSE"), await shop.category("t", "OTHER_INCOME")
    await shop.expense(chi, acc, 1_500_000)
    await shop.expense(thu, acc, 300_000)
    tr = await client.post(f"{ACCOUNTS}/transfer", headers=shop.admin, json={
        "id": uid(), "from_account_id": acc["id"], "to_account_id": other["id"], "amount": 2_000_000})
    assert tr.status_code == 201

    today = vn_today()
    res = await report(client, shop.admin, **{"from": (today - timedelta(days=1)).isoformat(), "to": today.isoformat(),
                                              "account_id": acc["id"]})
    assert res.status_code == 200, res.text
    r = res.json()
    # tài khoản tạo hôm nay: tồn đầu 0, dòng OPENING nằm trong kỳ (vào total_in)
    assert r["opening_balance"] == 0
    assert r["total_in"] == 5_000_000 + 300_000 and r["total_out"] == 1_500_000 + 2_000_000
    assert r["closing_balance"] == r["opening_balance"] + r["total_in"] - r["total_out"] == 1_800_000
    assert r["closing_balance"] == await balance(acc["id"])
    assert r["account_id"] == acc["id"] and r["from"] and r["to"] and r["as_of"].endswith("Z")
    by_type = {b["txn_type"]: b for b in r["breakdown"]}
    assert by_type["EXPENSE_OUT"] == {"txn_type": "EXPENSE_OUT", "total_in": 0, "total_out": 1_500_000, "count": 1}
    assert by_type["INCOME_IN"]["total_in"] == 300_000 and by_type["TRANSFER_OUT"]["total_out"] == 2_000_000
    assert by_type["OPENING"]["total_in"] == 5_000_000
    assert sum(b["count"] for b in r["breakdown"]) == r["total"] == len(r["items"]) == 4
    assert sum(b["total_in"] for b in r["breakdown"]) == r["total_in"]
    codes = {i["txn_type"]: i["expense_code"] for i in r["items"]}
    assert codes["EXPENSE_OUT"] == "PC000001" and codes["INCOME_IN"] == "PT000001" and codes["OPENING"] is None
    assert all(i["account_name"] and i["balance_after"] is not None for i in r["items"])
    times = [i["occurred_at"] for i in r["items"]]
    assert times == sorted(times)

    # tất cả tài khoản: chuyển quỹ gộp hai chân (D-04); tồn cuối = tổng số dư hiện tại
    allr = (await report(client, shop.admin, **{"from": today.isoformat(), "to": today.isoformat()})).json()
    assert allr["account_id"] is None
    types = {b["txn_type"]: b for b in allr["breakdown"]}
    assert types["TRANSFER_OUT"]["total_out"] == 2_000_000 and types["TRANSFER_IN"]["total_in"] == 2_000_000
    total_now = (await db_execute("SELECT COALESCE(SUM(current_balance),0) FROM accounts WHERE store_id = :s",
                                  s=shop.store_id))[0][0]
    assert allr["closing_balance"] == int(total_now)
    assert allr["closing_balance"] == allr["opening_balance"] + allr["total_in"] - allr["total_out"]


@pytest.mark.asyncio
async def test_report_day_boundaries_use_vietnam_midnight(client, monkeypatch):
    freeze_now(monkeypatch, utc(2026, 12, 15))
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(0)
    aid, sid = acc["id"], shop.store_id
    await raw_ledger(sid, aid, utc(2026, 9, 30, 16, 59, 59, 999999), 1_000)   # 30/9 23:59:59.999999 VN: tồn đầu
    await raw_ledger(sid, aid, utc(2026, 9, 30, 17, 0, 0), 200)                # 1/10 00:00:00 VN: trong kỳ
    await raw_ledger(sid, aid, utc(2026, 10, 31, 16, 59, 59, 999999), -50)     # 31/10 23:59:59.999999 VN: trong kỳ
    await raw_ledger(sid, aid, utc(2026, 10, 31, 17, 0, 0), 7)                 # 1/11 00:00:00 VN: ngoài kỳ

    r = (await report(client, shop.admin, **{"from": "2026-10-01", "to": "2026-10-31", "account_id": aid})).json()
    assert r["opening_balance"] == 1_000
    assert (r["total_in"], r["total_out"], r["closing_balance"], r["total"]) == (200, 50, 1_150, 2)
    nov = (await report(client, shop.admin, **{"from": "2026-11-01", "to": "2026-11-01", "account_id": aid})).json()
    assert nov["opening_balance"] == 1_150 and nov["total_in"] == 7 and nov["closing_balance"] == 1_157
    sept = (await report(client, shop.admin, **{"from": "2026-09-30", "to": "2026-09-30", "account_id": aid})).json()
    assert sept["opening_balance"] == 0 and sept["total_in"] == 1_000 and sept["closing_balance"] == 1_000


@pytest.mark.asyncio
async def test_report_account_created_mid_period_has_opening_row_in_period(client, monkeypatch):
    freeze_now(monkeypatch, utc(2026, 12, 15))
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(0)
    await raw_ledger(shop.store_id, acc["id"], utc(2026, 10, 10, 3, 0, 0), 4_000, "OPENING", "ACCOUNT_OPENING", acc["id"])
    await raw_ledger(shop.store_id, acc["id"], utc(2026, 10, 20, 3, 0, 0), -1_000, "EXPENSE_OUT")
    r = (await report(client, shop.admin, **{"from": "2026-10-01", "to": "2026-10-31", "account_id": acc["id"]})).json()
    assert r["opening_balance"] == 0 and r["total_in"] == 4_000 and r["total_out"] == 1_000
    assert r["closing_balance"] == 3_000
    assert {b["txn_type"] for b in r["breakdown"]} == {"OPENING", "EXPENSE_OUT"}
    later = (await report(client, shop.admin, **{"from": "2026-10-15", "to": "2026-10-31",
                                                  "account_id": acc["id"]})).json()
    assert later["opening_balance"] == 4_000 and later["closing_balance"] == 3_000


@pytest.mark.asyncio
async def test_report_all_accounts_includes_closed_and_inactive(client, monkeypatch):
    freeze_now(monkeypatch, utc(2026, 12, 15))
    shop = await Shop.create(client, roles=False)
    a, b = await shop.account(0), await shop.account(0)
    await raw_ledger(shop.store_id, a["id"], utc(2026, 10, 5), 100)
    await raw_ledger(shop.store_id, b["id"], utc(2026, 10, 6), 40)
    assert (await client.patch(f"{ACCOUNTS}/{b['id']}", headers=shop.admin, json={"status": "INACTIVE"})).status_code == 200
    r = (await report(client, shop.admin, **{"from": "2026-10-01", "to": "2026-10-31"})).json()
    assert r["total_in"] == 140 and r["closing_balance"] == 140
    only_b = await report(client, shop.admin, **{"from": "2026-10-01", "to": "2026-10-31", "account_id": b["id"]})
    assert only_b.status_code == 200 and only_b.json()["total_in"] == 40  # INACTIVE vẫn xem được


@pytest.mark.asyncio
async def test_report_future_from_has_opening_equal_current_and_empty_period(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(777)
    start = vn_today() + timedelta(days=10)
    r = (await report(client, shop.admin, **{"from": start.isoformat(), "to": (start + timedelta(days=5)).isoformat(),
                                              "account_id": acc["id"]})).json()
    assert r["opening_balance"] == 777 and r["closing_balance"] == 777 and r["items"] == [] and r["total"] == 0
    assert r["total_in"] == r["total_out"] == 0 and r["breakdown"] == []


@pytest.mark.asyncio
async def test_report_pagination_keeps_totals_and_as_of(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(10_000)
    cat = await shop.category()
    for _ in range(5):
        await shop.expense(cat, acc, 100)
    today = vn_today().isoformat()
    base = {"from": today, "to": today, "account_id": acc["id"], "limit": 2}
    p1 = (await report(client, shop.admin, **base)).json()
    assert len(p1["items"]) == 2 and p1["next_cursor"] and p1["total"] == 6  # OPENING + 5 phiếu
    # ghi thêm sau khi đọc trang 1: không lọt vào các trang sau và không đổi tổng (as_of nằm trong cursor)
    await shop.expense(cat, acc, 999)
    seen = [i["id"] for i in p1["items"]]
    cursor, pages = p1["next_cursor"], [p1]
    while cursor:
        page = (await report(client, shop.admin, **base, cursor=cursor)).json()
        pages.append(page)
        seen += [i["id"] for i in page["items"]]
        cursor = page["next_cursor"]
    assert len(seen) == len(set(seen)) == 6
    for p in pages:
        for k in ("opening_balance", "total_in", "total_out", "closing_balance", "total", "as_of", "breakdown"):
            assert p[k] == p1[k], k
    fresh = (await report(client, shop.admin, **{**base, "limit": 200})).json()
    assert fresh["total"] == 7 and fresh["as_of"] != p1["as_of"]


@pytest.mark.asyncio
async def test_report_range_and_param_validation(client):
    shop = await Shop.create(client, roles=False)
    ok = await report(client, shop.admin, **{"from": "2026-01-01", "to": "2026-12-31"})  # 365 ngày
    assert ok.status_code == 200
    leap = await report(client, shop.admin, **{"from": "2024-01-01", "to": "2024-12-31"})  # đúng 366 ngày
    assert leap.status_code == 200
    big = await report(client, shop.admin, **{"from": "2026-01-01", "to": "2027-01-01"})   # 366 ngày: ok
    assert big.status_code == 200
    too_big = await report(client, shop.admin, **{"from": "2026-01-01", "to": "2027-01-02"})  # 367 ngày
    assert too_big.status_code == 400 and too_big.json()["code"] == "REPORT_RANGE_TOO_LARGE"
    assert too_big.json()["details"] == {"max_days": 366}
    for params in ({"from": "2026-10-05", "to": "2026-10-01"}, {"from": "2026-10-01"}, {"to": "2026-10-01"}, {},
                   {"from": "2026-13-01", "to": "2026-13-02"}, {"from": "2026-10-01", "to": "2026-10-02", "limit": 0},
                   {"from": "2026-10-01", "to": "2026-10-02", "limit": 201},
                   {"from": "2026-10-01", "to": "2026-10-02", "cursor": "garbage!"},
                   {"from": "2026-10-01", "to": "2026-10-02", "account_id": "nope"}):
        res = await report(client, shop.admin, **params)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", params


@pytest.mark.asyncio
async def test_report_other_store_or_unknown_account_is_404(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    victim = await b.account(100)
    for aid in (victim["id"], uid()):
        res = await report(client, a.admin, **{"from": "2026-10-01", "to": "2026-10-02", "account_id": aid})
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"


@pytest.mark.asyncio
async def test_report_permissions_matrix_and_no_balance_in_403(client):
    shop = await Shop.create(client)
    acc = await shop.account(123_456)
    params = {"from": vn_today().isoformat(), "to": vn_today().isoformat()}
    for label, h in (("admin", shop.admin), ("mgr", shop.mgr)):
        for extra in ({}, {"account_id": acc["id"]}):
            res = await report(client, h, **params, **extra)
            assert res.status_code == 200, label
    for label, h in (("staff_w", shop.staff_w), ("staff", shop.staff), ("mgr_revoked", shop.mgr_revoked)):
        for extra in ({}, {"account_id": acc["id"]}):
            res = await report(client, h, **params, **extra)
            assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", label
            assert "123456" not in res.text and "123.456" not in res.text
    assert (await client.get(REPORT, params=params)).status_code == 401


@pytest.mark.asyncio
async def test_report_is_read_only_allowed_when_subscription_expired(client, monkeypatch):
    from app.core.config import settings
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    shop = await Shop.create(client, roles=False)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop.store_id)
    today = vn_today().isoformat()
    assert (await report(client, shop.admin, **{"from": today, "to": today})).status_code == 200
    assert (await client.get(EXP, headers=shop.admin)).status_code == 200

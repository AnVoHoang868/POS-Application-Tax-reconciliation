"""M9 lập, xem, liệt kê phiếu chi / phiếu thu khác: E5-E7 (ADR-M9-0001 mục 6, 7.1)."""
import asyncio
import json
from datetime import timedelta

import pytest

from app.core.limits import MAX_MONEY_VND
from tests.expenses.m9_helpers import (
    BALANCE_KEYS, CATS, EXP, Shop, assert_ledger_consistent, audit_rows, balance, find_numbers, freeze_now,
    ledger_rows, uid, utc,
)
from tests.helpers import db_execute


@pytest.mark.asyncio
async def test_create_expense_posts_ledger_and_never_returns_balance(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(5_000_000)
    cat = await shop.category("Tiền điện")
    res, body = await shop.expense(cat, acc, 1_500_000, recipient_name="  EVN Hà Nội ", description="Tiền điện tháng 10",
                                   headers={**shop.admin, "X-Device-Id": "dev-9"})
    data = res.json()
    assert data["id"] == body["id"] and data["expense_code"] == "PC000001"
    assert data["type"] == "EXPENSE" and data["status"] == "ACTIVE" and data["amount"] == 1_500_000
    assert data["recipient_name"] == "EVN Hà Nội" and data["description"] == "Tiền điện tháng 10"
    assert data["category"]["name"] == "Tiền điện" and data["account"]["id"] == acc["id"]
    assert data["created_by"]["id"] == shop.owner["user"]["id"]
    assert data["expense_time"].endswith("Z") and data["created_at"].endswith("Z")
    assert data["voided_at"] is None and data["voided_by"] is None and data["void_reason"] is None
    assert len(data["ledger_entries"]) == 1
    entry = data["ledger_entries"][0]
    assert (entry["txn_type"], entry["signed_amount"], entry["ref_type"]) == ("EXPENSE_OUT", -1_500_000, "EXPENSE")
    assert find_numbers(res.json(), BALANCE_KEYS) == []  # D-10: không bao giờ có số dư
    assert await balance(acc["id"]) == 3_500_000
    rows = await ledger_rows(body["id"])
    assert len(rows) == 1 and rows[0]["signed_amount"] == -1_500_000 and rows[0]["txn_type"] == "EXPENSE_OUT"
    note = (await db_execute("SELECT note FROM account_transactions WHERE ref_id = :i", i=body["id"]))[0][0]
    assert note == "Phiếu chi PC000001"
    logs = await audit_rows(body["id"])
    assert len(logs) == 1 and (logs[0]["module"], logs[0]["action"]) == ("EXPENSE", "CREATE")
    assert logs[0]["after"]["expense_code"] == "PC000001" and logs[0]["after"]["amount"] == 1_500_000
    assert logs[0]["device_id"] == "dev-9"
    await assert_ledger_consistent(acc["id"])


@pytest.mark.asyncio
async def test_other_income_uses_pt_counter_separate_from_pc(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(1_000)
    chi = await shop.category("Chi", "EXPENSE")
    thu = await shop.category("Thu", "OTHER_INCOME")
    r1, b1 = await shop.expense(chi, acc, 100)
    r2, b2 = await shop.expense(thu, acc, 300)
    r3, _ = await shop.expense(chi, acc, 100)
    r4, _ = await shop.expense(thu, acc, 300)
    assert [r.json()["expense_code"] for r in (r1, r2, r3, r4)] == ["PC000001", "PT000001", "PC000002", "PT000002"]
    assert r2.json()["type"] == "OTHER_INCOME"
    rows = await ledger_rows(b2["id"])
    assert (rows[0]["txn_type"], rows[0]["signed_amount"]) == ("INCOME_IN", 300)
    note = (await db_execute("SELECT note FROM account_transactions WHERE ref_id = :i", i=b2["id"]))[0][0]
    assert note == "Phiếu thu PT000001"
    assert await balance(acc["id"]) == 1_000 - 100 + 300 - 100 + 300


@pytest.mark.asyncio
async def test_codes_are_per_store(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    ra, _ = await a.expense(await a.category(), await a.account(10), 1)
    rb, _ = await b.expense(await b.category(), await b.account(10), 1)
    assert ra.json()["expense_code"] == rb.json()["expense_code"] == "PC000001"


@pytest.mark.asyncio
@pytest.mark.parametrize("amount", [0, -1, MAX_MONEY_VND + 1, 2 ** 63, 2 ** 70])
async def test_amount_out_of_range_is_expense_amount_invalid(client, amount):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100), await shop.category()
    res, _ = await shop.expense(cat, acc, amount, expect=None)
    assert res.status_code == 400, res.text
    assert res.json()["code"] == "EXPENSE_AMOUNT_INVALID"
    assert res.json()["details"] == {"min_amount": 1, "max_amount": MAX_MONEY_VND}
    assert await balance(acc["id"]) == 100


@pytest.mark.asyncio
@pytest.mark.parametrize("amount", ["1500", 1500.0, 1500.5, True, None])
async def test_amount_wrong_type_is_validation_failed(client, amount):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(10_000), await shop.category()
    res, _ = await shop.expense(cat, acc, amount, expect=None)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", amount


@pytest.mark.asyncio
async def test_amount_boundaries_one_and_max_accepted(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(MAX_MONEY_VND)
    chi, thu = await shop.category("c", "EXPENSE"), await shop.category("t", "OTHER_INCOME")
    await shop.expense(chi, acc, 1)
    await shop.expense(thu, acc, MAX_MONEY_VND)
    await shop.expense(chi, acc, MAX_MONEY_VND)
    assert await balance(acc["id"]) == MAX_MONEY_VND - 1


@pytest.mark.asyncio
async def test_missing_and_extra_fields_validation(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100), await shop.category()
    good = {"id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 1}
    for k in ("id", "category_id", "account_id", "amount"):
        bad = {kk: v for kk, v in good.items() if kk != k}
        assert (await client.post(EXP, headers=shop.admin, json=bad)).status_code == 400, k
    for extra in ({"store_id": shop.store_id}, {"payment_method": "CASH"}, {"balance_after": 1}):
        assert (await client.post(EXP, headers=shop.admin, json={**good, **extra})).status_code == 400
    for bad in ({"id": "nope"}, {"category_id": "nope"}, {"recipient_name": "x" * 256}, {"description": "y" * 1001},
                {"expense_time": "2026-10-01T10:00:00"}):  # thiếu múi giờ
        assert (await client.post(EXP, headers=shop.admin, json={**good, **bad})).status_code == 400, bad
    ok = await client.post(EXP, headers=shop.admin, json={**good, "recipient_name": "x" * 255,
                                                         "description": "y" * 1000})
    assert ok.status_code == 201
    blank = await client.post(EXP, headers=shop.admin, json={**good, "id": uid(), "recipient_name": "   ",
                                                            "description": ""})
    assert blank.status_code == 201 and blank.json()["recipient_name"] is None and blank.json()["description"] is None


@pytest.mark.asyncio
async def test_balance_exact_and_one_short(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000), await shop.category()
    short, _ = await shop.expense(cat, acc, 1_001, expect=None)
    assert short.status_code == 422 and short.json()["code"] == "ACCOUNT_BALANCE_INSUFFICIENT"
    assert short.json()["details"] == {"required": 1_001}  # chỉ `required`, không lộ số dư
    assert find_numbers(short.json(), BALANCE_KEYS) == []
    exact, _ = await shop.expense(cat, acc, 1_000)
    assert exact.status_code == 201 and await balance(acc["id"]) == 0
    again, _ = await shop.expense(cat, acc, 1, expect=None)
    assert again.status_code == 422
    # failures do not consume document codes
    assert exact.json()["expense_code"] == "PC000001"
    acc2 = await shop.account(10)
    nxt, _ = await shop.expense(cat, acc2, 10)
    assert nxt.json()["expense_code"] == "PC000002"


@pytest.mark.asyncio
async def test_insufficient_error_message_has_no_balance_number(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(7_654_321), await shop.category()
    res, _ = await shop.expense(cat, acc, 9_999_999, expect=None)
    assert res.status_code == 422
    assert "7654321" not in res.text and "7.654.321" not in res.text and "7,654,321" not in res.text
    assert set(res.json()["details"].keys()) == {"required"}


@pytest.mark.asyncio
async def test_allow_negative_account_can_go_below_zero(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100, allow_negative=True), await shop.category()
    res, _ = await shop.expense(cat, acc, 5_000)
    assert res.status_code == 201 and await balance(acc["id"]) == -4_900


@pytest.mark.asyncio
async def test_inactive_category_closed_and_inactive_account(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100), await shop.category()
    await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin, json={"status": "INACTIVE"})
    res, _ = await shop.expense(cat, acc, 1, expect=None)
    assert res.status_code == 422 and res.json()["code"] == "EXPENSE_CATEGORY_INACTIVE"

    cat2 = await shop.category()
    await client.patch(f"/api/v1/accounts/{acc['id']}", headers=shop.admin, json={"status": "INACTIVE"})
    res, _ = await shop.expense(cat2, acc, 1, expect=None)
    assert res.status_code == 422 and res.json()["code"] == "ACCOUNT_CLOSED"
    assert res.json()["details"] == {"status": "INACTIVE"}

    spare = await shop.account(0, name="spare")
    closed = await shop.account(0)
    assert (await client.post(f"/api/v1/accounts/{closed['id']}/close", headers=shop.admin)).status_code == 200
    res, _ = await shop.expense(cat2, closed, 1, expect=None)
    assert res.status_code == 422 and res.json()["code"] == "ACCOUNT_CLOSED"
    assert res.json()["details"] == {"status": "CLOSED"}
    del spare


@pytest.mark.asyncio
async def test_other_store_category_or_account_is_404(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    acc_a, cat_a = await a.account(100), await a.category()
    acc_b, cat_b = await b.account(100), await b.category()
    r1, _ = await a.expense(cat_b, acc_a, 1, expect=None)
    r2, _ = await a.expense(cat_a, acc_b, 1, expect=None)
    r3, _ = await a.expense({"id": uid()}, acc_a, 1, expect=None)
    for r in (r1, r2, r3):
        assert r.status_code == 404 and r.json()["code"] == "NOT_FOUND"
    assert await balance(acc_b["id"]) == 100


# ------------------------------------------------------------------ expense_time (P-2)
@pytest.mark.asyncio
async def test_expense_time_default_is_server_receive_time(client):
    shop = await Shop.create(client, roles=False)
    res, _ = await shop.expense(await shop.category(), await shop.account(10), 1)
    assert res.json()["expense_time"] is not None


@pytest.mark.asyncio
async def test_expense_time_window_boundaries(client, monkeypatch):
    # 2026-10-28 16:59:59Z = 23:59:59 giờ VN ngày 28/10; mốc sớm nhất = 00:00 VN 28/9 = 2026-09-27 17:00:00Z
    now = utc(2026, 10, 28, 16, 59, 59)
    freeze_now(monkeypatch, now)
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100_000), await shop.category()
    earliest = utc(2026, 9, 27, 17, 0, 0)

    ok_first, _ = await shop.expense(cat, acc, 1, expense_time=earliest.isoformat())      # ngày thứ 30, 00:00:00
    assert ok_first.status_code == 201
    ok_last, _ = await shop.expense(cat, acc, 1, expense_time=now.isoformat())             # đúng bây giờ
    assert ok_last.status_code == 201
    too_old, _ = await shop.expense(cat, acc, 1, expense_time=(earliest - timedelta(microseconds=1)).isoformat(),
                                    expect=None)                                           # ngày thứ 31
    assert too_old.status_code == 422 and too_old.json()["code"] == "EXPENSE_TIME_OUT_OF_RANGE"
    assert too_old.json()["details"] == {"earliest": "2026-09-27T17:00:00+00:00".replace("+00:00", "Z"),
                                         "latest": "2026-10-28T16:59:59+00:00".replace("+00:00", "Z")}
    future, _ = await shop.expense(cat, acc, 1, expense_time=(now + timedelta(microseconds=1)).isoformat(),
                                   expect=None)
    assert future.status_code == 422 and future.json()["code"] == "EXPENSE_TIME_OUT_OF_RANGE"
    # múi giờ khác vẫn được quy đúng: 2026-09-28T00:00:00+07:00 = mốc sớm nhất
    vn, _ = await shop.expense(cat, acc, 1, expense_time="2026-09-28T00:00:00+07:00")
    assert vn.json()["expense_time"] == "2026-09-27T17:00:00Z"
    vn_old, _ = await shop.expense(cat, acc, 1, expense_time="2026-09-27T23:59:59+07:00", expect=None)
    assert vn_old.status_code == 422


@pytest.mark.asyncio
async def test_expense_time_window_just_after_vn_midnight(client, monkeypatch):
    # 17:30Z ngày 28 = 00:30 VN ngày 29/10 -> mốc sớm nhất 00:00 VN 29/9 = 2026-09-28 17:00:00Z
    freeze_now(monkeypatch, utc(2026, 10, 28, 17, 30, 0))
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000), await shop.category()
    ok, _ = await shop.expense(cat, acc, 1, expense_time="2026-09-28T17:00:00Z")
    assert ok.status_code == 201
    bad, _ = await shop.expense(cat, acc, 1, expense_time="2026-09-28T16:59:59Z", expect=None)
    assert bad.status_code == 422 and bad.json()["details"]["earliest"] == "2026-09-28T17:00:00Z"


# ------------------------------------------------------------------ idempotency (D-05)
@pytest.mark.asyncio
async def test_same_id_same_body_returns_200_same_record(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(10_000), await shop.category()
    first, body = await shop.expense(cat, acc, 1_000, description="  một  ")
    again = await client.post(EXP, headers=shop.admin, json=body)
    assert again.status_code == 200 and again.json() == first.json()
    assert await balance(acc["id"]) == 9_000
    assert len(await ledger_rows(body["id"])) == 1
    assert len(await audit_rows(body["id"])) == 1  # lần gửi lại không ghi nhật ký
    # payload khác chỉ ở khoảng trắng (cùng sau chuẩn hóa) vẫn là cùng nội dung
    spaced = await client.post(EXP, headers=shop.admin, json={**body, "description": "một"})
    assert spaced.status_code == 200 and spaced.json()["id"] == body["id"]


@pytest.mark.asyncio
async def test_same_id_different_content_is_409_without_leak(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(10_000), await shop.category()
    _, body = await shop.expense(cat, acc, 1_000)
    for change in ({"amount": 1_001}, {"description": "khác"}, {"recipient_name": "ai đó"},
                   {"expense_time": utc(2026, 10, 28).isoformat()}):
        res = await client.post(EXP, headers=shop.admin, json={**body, **change})
        assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST", change
        assert res.json()["details"] == {"id": body["id"]}
    other_acc = await shop.account(100)
    res = await client.post(EXP, headers=shop.admin, json={**body, "account_id": other_acc["id"]})
    assert res.status_code == 409
    assert await balance(acc["id"]) == 9_000 and await balance(other_acc["id"]) == 100


@pytest.mark.asyncio
async def test_same_id_other_store_is_409_with_only_id(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    _, body = await a.expense(await a.category(), await a.account(100), 10)
    res = await client.post(EXP, headers=b.admin, json={
        "id": body["id"], "category_id": (await b.category())["id"], "account_id": (await b.account(100))["id"],
        "amount": 10})
    assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"
    assert res.json()["details"] == {"id": body["id"]}
    assert (await client.get(f"{EXP}/{body['id']}", headers=b.admin)).status_code == 404


@pytest.mark.asyncio
async def test_concurrent_same_id_creates_one_expense(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(10_000), await shop.category()
    body = {"id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 100}
    results = await asyncio.gather(*[client.post(EXP, headers=shop.admin, json=body) for _ in range(8)])
    codes = sorted(r.status_code for r in results)
    assert codes == [200] * 7 + [201], codes
    assert len({r.json()["expense_code"] for r in results}) == 1
    assert await balance(acc["id"]) == 9_900
    assert len(await ledger_rows(body["id"])) == 1
    await assert_ledger_consistent(acc["id"])


# ------------------------------------------------------------------ cờ thuế chụp theo phiếu (D-14)
@pytest.mark.asyncio
async def test_tax_flag_is_snapshotted_per_expense(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(10_000)
    cat = await shop.category("Tiền điện", deductible=True)
    p1, b1 = await shop.expense(cat, acc, 100)
    assert (await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin,
                               json={"is_tax_deductible": False})).status_code == 200
    p2, b2 = await shop.expense(cat, acc, 100)
    d1 = (await client.get(f"{EXP}/{b1['id']}", headers=shop.admin)).json()
    d2 = (await client.get(f"{EXP}/{b2['id']}", headers=shop.admin)).json()
    assert d1["is_tax_deductible"] is True and d1["category"]["is_tax_deductible"] is False
    assert d2["is_tax_deductible"] is False and d2["category"]["is_tax_deductible"] is False
    rows = await db_execute("SELECT id::text, is_tax_deductible FROM expenses WHERE store_id = :s", s=shop.store_id)
    assert {r[0]: r[1] for r in rows} == {b1["id"]: True, b2["id"]: False}
    listed = (await client.get(EXP, headers=shop.admin)).json()["items"]
    assert {i["id"]: i["is_tax_deductible"] for i in listed} == {b1["id"]: True, b2["id"]: False}
    assert p1.status_code == p2.status_code == 201


@pytest.mark.asyncio
async def test_tax_flag_race_each_expense_carries_old_or_new_flag(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(1_000_000)
    cat = await shop.category("Race", deductible=True)

    async def create():
        res, body = await shop.expense(cat, acc, 10)
        return body["id"]

    patch = client.patch(f"{CATS}/{cat['id']}", headers=shop.admin, json={"is_tax_deductible": False})
    out = await asyncio.gather(patch, *[create() for _ in range(6)])
    assert out[0].status_code == 200
    flags = [r[0] for r in await db_execute(
        "SELECT is_tax_deductible FROM expenses WHERE store_id = :s ORDER BY expense_code", s=shop.store_id)]
    assert len(flags) == 6
    # tuần tự hóa: một khúc True rồi một khúc False (không xen kẽ theo thứ tự lập)
    assert flags == sorted(flags, reverse=True), flags


# ------------------------------------------------------------------ đọc
@pytest.mark.asyncio
async def test_get_expense_and_isolation(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    _, body = await a.expense(await a.category(), await a.account(100), 5)
    got = await client.get(f"{EXP}/{body['id']}", headers=a.admin)
    assert got.status_code == 200 and got.json()["description"] is None and len(got.json()["ledger_entries"]) == 1
    assert find_numbers(got.json(), BALANCE_KEYS) == []
    for h, eid in ((b.admin, body["id"]), (a.admin, uid())):
        res = await client.get(f"{EXP}/{eid}", headers=h)
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
    for method in ("patch", "put", "delete"):
        assert (await getattr(client, method)(f"{EXP}/{body['id']}", headers=a.admin)).status_code == 405


@pytest.mark.asyncio
async def test_list_filters_summary_and_voided_excluded(client):
    shop = await Shop.create(client, roles=False)
    acc1, acc2 = await shop.account(10_000_000), await shop.account(10_000_000)
    chi, thu = await shop.category("Chi", "EXPENSE"), await shop.category("Thu", "OTHER_INCOME")
    _, e1 = await shop.expense(chi, acc1, 1_500_000)
    _, t1 = await shop.expense(thu, acc2, 300_000)
    _, e2 = await shop.expense(chi, acc1, 200_000)
    assert (await client.post(f"{EXP}/{e2['id']}/void", headers=shop.admin, json={"reason": "nhầm"})).status_code == 200

    page = (await client.get(EXP, headers=shop.admin)).json()
    assert page["total"] == 3 and len(page["items"]) == 3
    assert page["summary"] == {"total_expense": 1_500_000, "total_other_income": 300_000, "count": 2}
    assert "description" not in page["items"][0] and "ledger_entries" not in page["items"][0]
    assert find_numbers(page, BALANCE_KEYS) == []

    voided = (await client.get(EXP, headers=shop.admin, params={"status": "VOIDED"})).json()
    assert voided["total"] == 1 and voided["summary"] == {"total_expense": 0, "total_other_income": 0, "count": 0}
    only_thu = (await client.get(EXP, headers=shop.admin, params={"type": "OTHER_INCOME"})).json()
    assert [i["id"] for i in only_thu["items"]] == [t1["id"]]
    assert only_thu["summary"] == {"total_expense": 0, "total_other_income": 300_000, "count": 1}
    by_acc = (await client.get(EXP, headers=shop.admin, params={"account_id": acc2["id"]})).json()
    assert by_acc["total"] == 1
    by_cat = (await client.get(EXP, headers=shop.admin, params={"category_id": chi["id"]})).json()
    assert by_cat["total"] == 2 and by_cat["summary"]["count"] == 1
    assert e1["id"] in {i["id"] for i in by_cat["items"]}


@pytest.mark.asyncio
async def test_list_date_filter_uses_vietnam_day_boundaries(client, monkeypatch):
    freeze_now(monkeypatch, utc(2026, 10, 10, 0, 0, 0))
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000), await shop.category()
    _, last_of_oct1 = await shop.expense(cat, acc, 1, expense_time="2026-10-01T16:59:59Z")  # 23:59:59 VN 1/10
    _, first_of_oct2 = await shop.expense(cat, acc, 1, expense_time="2026-10-01T17:00:00Z")  # 00:00:00 VN 2/10
    day1 = (await client.get(EXP, headers=shop.admin, params={"from": "2026-10-01", "to": "2026-10-01"})).json()
    day2 = (await client.get(EXP, headers=shop.admin, params={"from": "2026-10-02", "to": "2026-10-02"})).json()
    assert [i["id"] for i in day1["items"]] == [last_of_oct1["id"]]
    assert [i["id"] for i in day2["items"]] == [first_of_oct2["id"]]
    both = (await client.get(EXP, headers=shop.admin, params={"from": "2026-10-01", "to": "2026-10-02"})).json()
    assert both["total"] == 2


@pytest.mark.asyncio
async def test_list_keyset_pagination_stable_and_summary_same_on_every_page(client, monkeypatch):
    freeze_now(monkeypatch, utc(2026, 10, 20, 0, 0, 0))
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    times = ["2026-10-05T01:00:00Z", "2026-10-03T01:00:00Z", "2026-10-05T01:00:00Z", "2026-10-04T01:00:00Z",
             "2026-10-01T01:00:00Z"]
    for i, t in enumerate(times):
        await shop.expense(cat, acc, 10 * (i + 1), expense_time=t)
    full = (await client.get(EXP, headers=shop.admin, params={"limit": 200})).json()
    expected = [i["id"] for i in full["items"]]
    assert [i["expense_time"] for i in full["items"]] == sorted((i["expense_time"] for i in full["items"]),
                                                                reverse=True)
    seen, cursor, summaries = [], None, []
    for _ in range(10):
        params = {"limit": 2, **({"cursor": cursor} if cursor else {})}
        page = (await client.get(EXP, headers=shop.admin, params=params)).json()
        seen += [i["id"] for i in page["items"]]
        summaries.append(page["summary"])
        assert page["total"] == 5
        cursor = page["next_cursor"]
        if cursor is None:
            break
    assert seen == expected and len(set(seen)) == 5
    assert all(s == summaries[0] for s in summaries) and summaries[0]["count"] == 5
    assert summaries[0]["total_expense"] == 10 + 20 + 30 + 40 + 50


@pytest.mark.asyncio
async def test_list_filter_other_store_ids_404_and_param_validation(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    acc_b, cat_b = await b.account(10), await b.category()
    for params in ({"account_id": acc_b["id"]}, {"category_id": cat_b["id"]}, {"account_id": uid()}):
        res = await client.get(EXP, headers=a.admin, params=params)
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND", params
    for params in ({"limit": 0}, {"limit": 201}, {"from": "2026-13-01"}, {"from": "2026-10-05", "to": "2026-10-01"},
                   {"type": "X"}, {"status": "X"}, {"cursor": "garbage!"}, {"account_id": "nope"}):
        res = await client.get(EXP, headers=a.admin, params=params)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", params
    ok = await client.get(EXP, headers=a.admin, params={"limit": 200})
    assert ok.status_code == 200

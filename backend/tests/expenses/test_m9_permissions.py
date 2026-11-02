"""M9 ma trận quyền, gói chỉ đọc, cách ly cửa hàng, không lộ số dư (ADR-M9-0001 6.3, 9, 10)."""
import pytest

from tests.expenses.m9_helpers import (
    BALANCE_KEYS, CASHBOOK, CATS, EXP, Shop, balance, find_numbers, uid,
)
from tests.helpers import create_staff, db_execute, login

OPTIONS = f"{CASHBOOK}/account-options"
REPORT = f"{CASHBOOK}/report"


@pytest.mark.asyncio
async def test_expense_matrix_roles_with_and_without_cashbook_flag(client):
    shop = await Shop.create(client)
    acc, cat = await shop.account(100_000), await shop.category()
    _, seed = await shop.expense(cat, acc, 10)
    allowed = {"admin": shop.admin, "mgr": shop.mgr, "staff_w": shop.staff_w}
    denied = {"staff": shop.staff, "mgr_revoked": shop.mgr_revoked}
    for label, h in allowed.items():
        created, body = await shop.expense(cat, acc, 10, headers=h)
        assert created.status_code == 201, label
        assert (await client.get(EXP, headers=h)).status_code == 200, label
        assert (await client.get(f"{EXP}/{body['id']}", headers=h)).status_code == 200, label
        assert (await client.get(OPTIONS, headers=h)).status_code == 200, label
        # STAFF được cấp xem mọi phiếu của cửa hàng (không lọc theo created_by)
        assert (await client.get(f"{EXP}/{seed['id']}", headers=h)).status_code == 200, label
    for label, h in denied.items():
        body = {"id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 10}
        for r in (await client.post(EXP, headers=h, json=body), await client.get(EXP, headers=h),
                  await client.get(f"{EXP}/{seed['id']}", headers=h), await client.get(OPTIONS, headers=h),
                  await client.get(REPORT, headers=h, params={"from": "2026-10-01", "to": "2026-10-02"})):
            assert r.status_code == 403 and r.json()["code"] == "PERMISSION_DENIED", label
        # 403 thắng 400: thân sai vẫn trả 403
        assert (await client.post(EXP, headers=h, json={})).status_code == 403, label
    assert (await client.post(EXP, json={})).status_code == 401
    assert (await client.get(EXP, headers={"Authorization": "Bearer bad"})).status_code == 401


@pytest.mark.asyncio
async def test_must_change_password_blocks_m9(client):
    shop = await Shop.create(client, roles=False)
    s = await create_staff(client, shop.admin, "MANAGER", "mc")
    tok = (await login(client, s["email"], s["password"])).json()["access_token"]
    for res in (await client.get(EXP, headers={"Authorization": f"Bearer {tok}"}),
                await client.get(OPTIONS, headers={"Authorization": f"Bearer {tok}"})):
        assert res.status_code == 403 and res.json()["code"] == "AUTH_MUST_CHANGE_PASSWORD"


@pytest.mark.asyncio
async def test_account_options_have_no_balance_and_respect_status_and_store(client):
    shop = await Shop.create(client)
    other = await Shop.create(client, roles=False)
    foreign = await other.account(100, name="Của người khác")
    a = await shop.account(9_999_999, kind="BANK", name="VCB 0123", bank_name="Vietcombank")
    b = await shop.account(0, name="Ví phụ")
    await client.patch(f"/api/v1/accounts/{b['id']}", headers=shop.admin, json={"status": "INACTIVE"})
    for h in (shop.admin, shop.mgr, shop.staff_w):
        res = await client.get(OPTIONS, headers=h)
        assert res.status_code == 200
        items = res.json()
        ids = {i["id"] for i in items}
        assert a["id"] in ids and b["id"] not in ids and foreign["id"] not in ids
        assert find_numbers(items, BALANCE_KEYS | {"account_number"}) == []
        assert set(items[0].keys()) == {"id", "name", "account_type", "bank_name", "is_default", "status"}
        assert "9999999" not in res.text
    all_ = (await client.get(OPTIONS, headers=shop.admin, params={"include_inactive": "true"})).json()
    assert {i["id"] for i in all_} >= {a["id"], b["id"]}
    default_first = [i["is_default"] for i in all_]
    assert default_first == sorted(default_first, reverse=True)


@pytest.mark.asyncio
async def test_cross_store_access_is_404_everywhere(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    acc_b, cat_b = await b.account(100), await b.category()
    _, exp_b = await b.expense(cat_b, acc_b, 1)
    checks = [
        await client.get(f"{EXP}/{exp_b['id']}", headers=a.admin),
        await client.post(f"{EXP}/{exp_b['id']}/void", headers=a.admin, json={"reason": "x"}),
        await client.patch(f"{CATS}/{cat_b['id']}", headers=a.admin, json={"name": "pwn"}),
        await client.get(EXP, headers=a.admin, params={"account_id": acc_b["id"]}),
        await client.get(EXP, headers=a.admin, params={"category_id": cat_b["id"]}),
        await client.get(REPORT, headers=a.admin, params={"from": "2026-10-01", "to": "2026-10-02",
                                                          "account_id": acc_b["id"]}),
    ]
    for r in checks:
        assert r.status_code == 404 and r.json()["code"] == "NOT_FOUND"
    post = await client.post(EXP, headers=a.admin, json={"id": uid(), "category_id": cat_b["id"],
                                                         "account_id": (await a.account(10))["id"], "amount": 1})
    assert post.status_code == 404
    assert (await client.get(EXP, headers=b.admin)).json()["total"] == 1
    assert await balance(acc_b["id"]) == 99


@pytest.mark.asyncio
async def test_store_id_in_body_is_rejected_not_trusted(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    acc, cat = await a.account(100), await a.category()
    res = await client.post(EXP, headers=a.admin, json={
        "id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 1, "store_id": b.store_id})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_no_balance_anywhere_in_expense_responses_for_any_role(client):
    shop = await Shop.create(client)
    acc, cat = await shop.account(424_242), await shop.category()
    outputs = []
    for h in (shop.admin, shop.mgr, shop.staff_w):
        res, body = await shop.expense(cat, acc, 1_000, headers=h)
        outputs += [res.json(), (await client.get(f"{EXP}/{body['id']}", headers=h)).json(),
                    (await client.get(EXP, headers=h)).json()]
    voided = await client.post(f"{EXP}/{body['id']}/void", headers=shop.admin, json={"reason": "x"})
    outputs.append(voided.json())
    for out in outputs:
        assert find_numbers(out, BALANCE_KEYS) == []
    too_much, _ = await shop.expense(cat, acc, 10 ** 9, headers=shop.staff_w, expect=None)
    assert too_much.status_code == 422 and set(too_much.json()["details"]) == {"required"}


@pytest.mark.asyncio
async def test_subscription_read_only_blocks_writes_not_reads_and_403_beats_400(client, monkeypatch):
    from app.core.config import settings
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    shop = await Shop.create(client)
    acc, cat = await shop.account(10_000), await shop.category()
    done, body = await shop.expense(cat, acc, 100)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop.store_id)

    blocked = [
        await client.post(EXP, headers=shop.admin, json={"id": uid(), "category_id": cat["id"],
                                                         "account_id": acc["id"], "amount": 1}),
        await client.post(EXP, headers=shop.admin, json=body),                       # gửi lại cũng bị chặn (AC-M9-37)
        await client.post(f"{EXP}/{body['id']}/void", headers=shop.admin, json={"reason": "x"}),
        await client.post(CATS, headers=shop.admin, json={"name": "n", "type": "EXPENSE", "is_tax_deductible": True}),
        await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin, json={"status": "INACTIVE"}),
        await client.post(EXP, headers=shop.admin, json={}),                         # 403 gói thắng 400 thân
        await client.post(f"{EXP}/{body['id']}/void", headers=shop.admin, json={}),
    ]
    for r in blocked:
        assert r.status_code == 403 and r.json()["code"] == "SUBSCRIPTION_READ_ONLY"
    # thiếu quyền vẫn là PERMISSION_DENIED (quyền kiểm trước gói)
    assert (await client.post(EXP, headers=shop.staff, json={})).json()["code"] == "PERMISSION_DENIED"
    for r in (await client.get(EXP, headers=shop.admin), await client.get(f"{EXP}/{body['id']}", headers=shop.admin),
              await client.get(CATS, headers=shop.admin), await client.get(OPTIONS, headers=shop.admin)):
        assert r.status_code == 200
    assert await balance(acc["id"]) == 9_900 and done.status_code == 201


@pytest.mark.asyncio
async def test_active_and_grace_subscription_can_write(client, monkeypatch):
    from app.core.config import settings
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100), await shop.category()
    await shop.expense(cat, acc, 1)  # TRIAL ghi được
    await db_execute("UPDATE store_subscriptions SET status = 'ACTIVE', current_period_end = now() + interval '30 days' "
                     "WHERE store_id = :s", s=shop.store_id)
    await shop.expense(cat, acc, 1)

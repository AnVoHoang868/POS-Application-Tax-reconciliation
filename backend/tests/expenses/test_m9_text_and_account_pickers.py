"""M9: ký tự điều khiển/bidi (SEC-M9-04), header thiết bị, StrictBool, và chọn tài khoản không số dư cho M3/M8 (SEC-M9-09)."""
import pytest

from tests.expenses.m9_helpers import (
    BALANCE_KEYS, CATS, EXP, Shop, balance, find_numbers, uid,
)
from tests.helpers import ready_staff

BAD = ["a\x00b", "a\tb", "a​b", "a‏b", "a‪b", "a‮b", "a⁦b", "a⁩b", "a﻿b", "a\x1fb"]


@pytest.mark.asyncio
@pytest.mark.parametrize("bad", BAD)
async def test_category_name_and_expense_texts_reject_control_and_bidi(client, bad):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000), await shop.category()
    res = await client.post(CATS, headers=shop.admin, json={"name": bad, "type": "EXPENSE", "is_tax_deductible": True})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert (await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin, json={"name": bad})).status_code == 400
    base = {"id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 1}
    for field in ("recipient_name", "description"):
        res = await client.post(EXP, headers=shop.admin, json={**base, field: bad})
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", (field, bad)
    _, ok_body = await shop.expense(cat, acc, 1)
    res = await client.post(f"{EXP}/{ok_body['id']}/void", headers=shop.admin, json={"reason": bad})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert await balance(acc["id"]) == 999


@pytest.mark.asyncio
async def test_description_allows_newline_but_names_do_not(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100), await shop.category()
    res, _ = await shop.expense(cat, acc, 1, description="dòng 1\ndòng 2")
    assert res.json()["description"] == "dòng 1\ndòng 2"
    for field_body in ({"recipient_name": "a\nb"},):
        bad = await client.post(EXP, headers=shop.admin, json={
            "id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 1, **field_body})
        assert bad.status_code == 400
    assert (await client.post(CATS, headers=shop.admin, json={
        "name": "a\nb", "type": "EXPENSE", "is_tax_deductible": True})).status_code == 400
    # ký tự Unicode hợp lệ (tiếng Việt, emoji không ghép) vẫn qua
    ok = await client.post(CATS, headers=shop.admin, json={"name": "Điện ⚡ nước", "type": "EXPENSE",
                                                           "is_tax_deductible": False})
    assert ok.status_code == 201


@pytest.mark.asyncio
async def test_device_id_header_over_100_chars_is_400_and_100_ok(client):
    shop = await Shop.create(client, roles=False)
    body = {"name": "H1", "type": "EXPENSE", "is_tax_deductible": True}
    bad = await client.post(CATS, headers={**shop.admin, "X-Device-Id": "d" * 101}, json=body)
    assert bad.status_code == 400 and bad.json()["code"] == "VALIDATION_FAILED"
    ok = await client.post(CATS, headers={**shop.admin, "X-Device-Id": "d" * 100}, json=body)
    assert ok.status_code == 201


@pytest.mark.asyncio
@pytest.mark.parametrize("value", ["true", 1, 0, "false", None])
async def test_is_tax_deductible_must_be_json_boolean(client, value):
    shop = await Shop.create(client, roles=False)
    cat = await shop.category()
    res = await client.post(CATS, headers=shop.admin, json={"name": "SB", "type": "EXPENSE", "is_tax_deductible": value})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    res = await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin, json={"is_tax_deductible": value})
    assert res.status_code == 400


# ------------------------------------------------------------------ chọn tài khoản cho M3 / M8
IMPORT_PICK = "/api/v1/import-receipts/payment-accounts"
RETURN_PICK = "/api/v1/returns/refund-accounts"


@pytest.mark.asyncio
async def test_payment_accounts_for_import_receipts_permissions_and_no_balance(client):
    shop = await Shop.create(client, roles=False)
    other = await Shop.create(client, roles=False)
    foreign = await other.account(5, name="Ngoài")
    active = await shop.account(7_777_777, kind="BANK", name="VCB pick", bank_name="Vietcombank")
    inactive = await shop.account(0, name="Tạm ngưng")
    await client.patch(f"/api/v1/accounts/{inactive['id']}", headers=shop.admin, json={"status": "INACTIVE"})
    mgr = (await ready_staff(client, shop.admin, "MANAGER", "mi"))["headers"]
    granted = (await ready_staff(client, shop.admin, "STAFF", "si", permissions={"grant": ["import.create"], "revoke": []}))["headers"]
    plain = (await ready_staff(client, shop.admin, "STAFF", "sp"))["headers"]
    revoked = (await ready_staff(client, shop.admin, "MANAGER", "mr", permissions={"grant": [], "revoke": ["import.create"]}))["headers"]
    for h in (shop.admin, mgr, granted):
        res = await client.get(IMPORT_PICK, headers=h)
        assert res.status_code == 200
        ids = {a["id"] for a in res.json()}
        assert active["id"] in ids and inactive["id"] not in ids and foreign["id"] not in ids
        assert set(res.json()[0]) == {"id", "name", "account_type", "bank_name", "is_default", "status"}
        assert find_numbers(res.json(), BALANCE_KEYS | {"account_number"}) == [] and "7777777" not in res.text
        assert {a["status"] for a in res.json()} == {"ACTIVE"}
    for h in (plain, revoked):
        res = await client.get(IMPORT_PICK, headers=h)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert (await client.get(IMPORT_PICK)).status_code == 401
    # đường dẫn tĩnh không bị nuốt bởi /{receipt_id}
    assert (await client.get("/api/v1/import-receipts", headers=mgr)).status_code == 200


@pytest.mark.asyncio
async def test_refund_accounts_for_returns_permissions_and_no_balance(client):
    shop = await Shop.create(client, roles=False)
    other = await Shop.create(client, roles=False)
    foreign = await other.account(5, name="Ngoài")
    active = await shop.account(4_242_424, name="Két")
    inactive = await shop.account(0, name="Ngưng")
    await client.patch(f"/api/v1/accounts/{inactive['id']}", headers=shop.admin, json={"status": "INACTIVE"})
    staff = (await ready_staff(client, shop.admin, "STAFF", "sr"))["headers"]          # STAFF mặc định có return.create
    mgr = (await ready_staff(client, shop.admin, "MANAGER", "mr2"))["headers"]
    denied = (await ready_staff(client, shop.admin, "STAFF", "sd", permissions={"grant": [], "revoke": ["return.create"]}))["headers"]
    for h in (shop.admin, mgr, staff):
        res = await client.get(RETURN_PICK, headers=h)
        assert res.status_code == 200
        ids = {a["id"] for a in res.json()}
        assert active["id"] in ids and inactive["id"] not in ids and foreign["id"] not in ids
        assert find_numbers(res.json(), BALANCE_KEYS | {"account_number"}) == [] and "4242424" not in res.text
    res = await client.get(RETURN_PICK, headers=denied)
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert (await client.get(RETURN_PICK)).status_code == 401
    assert (await client.get("/api/v1/returns", headers=staff)).status_code == 200

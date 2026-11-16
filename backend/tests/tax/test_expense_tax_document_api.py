"""M9 nhận 3 trường chứng từ và `PUT /tax/expenses/{id}/document` (ADR S3): hash tương thích, quyền, audit, bất biến."""
import hashlib
import json

import pytest

from app.core.config import settings
from tests.expenses.m9_helpers import EXP, Shop, audit_rows, ledger_rows
from tests.helpers import db_execute, ready_staff

DOC = "/api/v1/tax/expenses/{}/document"
HOA_DON = {"document_type": "HOA_DON", "document_ref": "HD-0001", "pit_expense_group": "D"}


def _legacy_hash(body: dict) -> str:
    """Công thức băm của M9 TRƯỚC M11 (viết lại độc lập): không có ba trường chứng từ."""
    canonical = json.dumps({
        "category_id": body["category_id"], "account_id": body["account_id"], "amount": body["amount"],
        "expense_time": None, "recipient_name": None, "description": None,
    }, sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


async def _stored(expense_id: str) -> tuple:
    return (await db_execute("SELECT document_type, document_ref, pit_expense_group, request_hash FROM expenses "
                             "WHERE id = :i", i=expense_id))[0]


@pytest.mark.asyncio
async def test_old_format_request_keeps_hash_and_replays_200(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    first, body = await shop.expense(cat, acc, 100_000)
    assert first.json()["document_type"] == "NONE" and first.json()["pit_expense_group"] == "NONE"
    assert (await _stored(first.json()["id"]))[3] == _legacy_hash(body)   # hash không đổi

    again = await client.post(EXP, headers=shop.admin, json=body)

    assert again.status_code == 200 and again.json()["id"] == first.json()["id"]
    assert len(await ledger_rows(body["id"])) == 1


@pytest.mark.asyncio
async def test_create_with_document_fields_and_replay_rules(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    first, body = await shop.expense(cat, acc, 100_000, **HOA_DON)
    assert first.json()["document_ref"] == "HD-0001" and first.json()["pit_expense_group"] == "D"
    assert (await _stored(body["id"]))[:3] == ("HOA_DON", "HD-0001", "D")

    same = await client.post(EXP, headers=shop.admin, json=body)
    changed = await client.post(EXP, headers=shop.admin, json={**body, "pit_expense_group": "E"})
    no_fields = await client.post(EXP, headers=shop.admin, json={k: v for k, v in body.items() if k not in HOA_DON})

    assert same.status_code == 200
    assert changed.status_code == 409 and changed.json()["code"] == "DUPLICATE_REQUEST"
    assert no_fields.status_code == 409 and no_fields.json()["code"] == "DUPLICATE_REQUEST"


@pytest.mark.asyncio
async def test_create_rejects_invalid_document_combinations(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    income = await shop.category(type_="OTHER_INCOME")
    bad_bodies = [
        {"document_type": "HOA_DON", "pit_expense_group": "D"},                          # thiếu số hóa đơn
        {"document_type": "NONE", "document_ref": "X", "pit_expense_group": "NONE"},     # NONE mà có số
        {"document_type": "PHIEU", "pit_expense_group": "D"},                            # loại chứng từ lạ
        {"document_type": "HOA_DON", "document_ref": "HD-1", "pit_expense_group": "Đ"},  # nhóm phải là mã ASCII DD
        {"document_type": "HOA_DON", "document_ref": "HD-1", "pit_expense_group": "X"},
    ]
    for extra in bad_bodies:
        res, _ = await shop.expense(cat, acc, 1_000, expect=None, **extra)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", (extra, res.text)
    for extra in ({"pit_expense_group": "D"}, {"document_type": "BANG_KE", "document_ref": "BK-1"}, HOA_DON):
        res, _ = await shop.expense(income, acc, 1_000, expect=None, **extra)   # phiếu thu khác không có chứng từ chi
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", (extra, res.text)
    assert (await shop.expense(income, acc, 1_000, expect=201))[0].json()["document_type"] == "NONE"


@pytest.mark.asyncio
async def test_put_document_updates_only_three_fields_and_audits(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    created, body = await shop.expense(cat, acc, 100_000)
    before = await _stored(body["id"])
    ledger_before = await ledger_rows(body["id"])

    res = await client.put(DOC.format(body["id"]), headers=shop.admin, json=HOA_DON)

    assert res.status_code == 200, res.text
    out = res.json()
    assert (out["document_type"], out["document_ref"], out["pit_expense_group"]) == ("HOA_DON", "HD-0001", "D")
    assert out["amount"] == 100_000 and out["status"] == "ACTIVE"
    after = await _stored(body["id"])
    assert after[:3] == ("HOA_DON", "HD-0001", "D") and after[3] == before[3]    # request_hash không đổi
    assert await ledger_rows(body["id"]) == ledger_before                        # sổ cái không đổi
    assert (await client.post(EXP, headers=shop.admin, json=body)).status_code == 200   # gửi lại cũ vẫn 200
    entry = [a for a in await audit_rows(body["id"]) if a["action"] == "SET_TAX_DOCUMENT"]
    assert len(entry) == 1 and entry[0]["before"]["document_type"] == "NONE"
    assert entry[0]["after"]["document_ref"] == "HD-0001" and created.json()["document_type"] == "NONE"

    cleared = await client.put(DOC.format(body["id"]), headers=shop.admin,
                               json={"document_type": "NONE", "pit_expense_group": "NONE"})
    assert cleared.status_code == 200 and cleared.json()["document_ref"] is None


@pytest.mark.asyncio
async def test_put_document_validation_voided_and_income(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    income = await shop.category(type_="OTHER_INCOME")
    _, body = await shop.expense(cat, acc, 100_000)
    _, income_body = await shop.expense(income, acc, 1_000)
    url = DOC.format(body["id"])

    missing_ref = await client.put(url, headers=shop.admin, json={"document_type": "HOA_DON", "pit_expense_group": "B"})
    extra_field = await client.put(url, headers=shop.admin, json={**HOA_DON, "amount": 1})
    on_income = await client.put(DOC.format(income_body["id"]), headers=shop.admin, json=HOA_DON)
    assert missing_ref.status_code == 400 and extra_field.status_code == 400
    assert on_income.status_code == 400 and on_income.json()["code"] == "VALIDATION_FAILED"

    await client.post(f"{EXP}/{body['id']}/void", headers=shop.admin, json={"reason": "Nhập nhầm"})
    voided = await client.put(url, headers=shop.admin, json=HOA_DON)
    assert voided.status_code == 409 and voided.json()["code"] == "EXPENSE_ALREADY_VOIDED"
    assert (await _stored(body["id"]))[0] == "NONE"


@pytest.mark.asyncio
async def test_put_document_permission_matrix_and_store_isolation(client):
    shop, other = await Shop.create(client, roles=True), await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    _, body = await shop.expense(cat, acc, 100_000)
    url = DOC.format(body["id"])
    grant = lambda *flags: {"grant": list(flags), "revoke": []}  # noqa: E731
    delegated = (await ready_staff(client, shop.admin, "STAFF", "taxm", permissions=grant("tax.manage")))["headers"]
    viewer = (await ready_staff(client, shop.admin, "STAFF", "taxv", permissions=grant("tax.view")))["headers"]

    for headers in (shop.mgr, shop.staff, shop.staff_w, viewer):    # mặc định MANAGER/STAFF không có tax.manage
        res = await client.put(url, headers=headers, json=HOA_DON)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert (await client.put(url, headers=delegated, json=HOA_DON)).status_code == 200     # cờ quyền, không theo vai trò
    assert (await client.put(url, headers=shop.admin, json={**HOA_DON, "pit_expense_group": "E"})).status_code == 200
    cross = await client.put(url, headers=other.admin, json=HOA_DON)
    assert cross.status_code == 404                                                         # cửa hàng khác: 404, không 403
    assert (await client.put(url, json=HOA_DON)).status_code == 401
    assert (await _stored(body["id"]))[2] == "E"


@pytest.mark.asyncio
async def test_put_document_is_blocked_when_subscription_expired(client, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    shop = await Shop.create(client, roles=True)
    acc, cat = await shop.account(1_000_000), await shop.category()
    _, body = await shop.expense(cat, acc, 100_000)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop.store_id)

    blocked = await client.put(DOC.format(body["id"]), headers=shop.admin, json=HOA_DON)
    no_perm = await client.put(DOC.format(body["id"]), headers=shop.staff, json=HOA_DON)

    assert blocked.status_code == 403 and blocked.json()["code"] == "SUBSCRIPTION_READ_ONLY"
    assert no_perm.json()["code"] == "PERMISSION_DENIED"       # quyền kiểm trước gói
    assert (await _stored(body["id"]))[0] == "NONE"


@pytest.mark.asyncio
async def test_create_with_document_fields_requires_tax_manage_before_replay(client):
    shop = await Shop.create(client, roles=True)
    acc, cat = await shop.account(1_000_000), await shop.category()
    both = (await ready_staff(client, shop.admin, "STAFF", "both", permissions={
        "grant": ["cashbook.write", "tax.manage"], "revoke": []}))["headers"]

    denied, body = await shop.expense(cat, acc, 1_000, headers=shop.staff_w, expect=None, **HOA_DON)
    plain, _ = await shop.expense(cat, acc, 2_000, headers=shop.staff_w)                 # không chứng từ: như cũ
    granted, granted_body = await shop.expense(cat, acc, 3_000, headers=both, **HOA_DON)
    replay_no_flag = await client.post(EXP, headers=shop.staff_w, json=granted_body)     # replay cũng kiểm cờ trước
    replay_with_flag = await client.post(EXP, headers=both, json=granted_body)

    assert denied.status_code == 403 and denied.json()["code"] == "PERMISSION_DENIED"
    assert denied.json()["details"] == {"required": ["tax.manage"]}
    assert await db_execute("SELECT count(*) FROM expenses WHERE id = :i", i=body["id"]) == [(0,)]
    assert plain.json()["document_type"] == "NONE"
    assert replay_no_flag.status_code == 403 and replay_with_flag.status_code == 200
    creates = [a for a in await audit_rows(granted.json()["id"]) if a["action"] == "CREATE"]
    assert len(creates) == 1
    assert {k: creates[0]["after"][k] for k in HOA_DON} == HOA_DON


@pytest.mark.asyncio
async def test_put_same_document_twice_is_a_noop_without_new_audit(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    _, body = await shop.expense(cat, acc, 100_000)

    first = await client.put(DOC.format(body["id"]), headers=shop.admin, json=HOA_DON)
    again = await client.put(DOC.format(body["id"]), headers=shop.admin, json=HOA_DON)

    assert first.status_code == 200 and again.status_code == 200 and again.json() == first.json()
    assert len([a for a in await audit_rows(body["id"]) if a["action"] == "SET_TAX_DOCUMENT"]) == 1


@pytest.mark.asyncio
async def test_income_voucher_error_names_the_offending_field(client):
    shop = await Shop.create(client, roles=False)
    acc, income = await shop.account(1_000_000), await shop.category(type_="OTHER_INCOME")
    _, body = await shop.expense(income, acc, 1_000)

    group_only = await client.put(DOC.format(body["id"]), headers=shop.admin,
                                  json={"document_type": "NONE", "pit_expense_group": "D"})
    document = await client.put(DOC.format(body["id"]), headers=shop.admin, json=HOA_DON)

    assert group_only.json()["details"]["fields"][0]["field"] == "pit_expense_group"
    assert document.json()["details"]["fields"][0]["field"] == "document_type"


@pytest.mark.asyncio
async def test_plan_without_tax_feature_gets_entitlement_required_after_permission_check(client, monkeypatch):
    from app.services import entitlements

    async def no_features(db, store_id):
        return frozenset()

    monkeypatch.setattr(entitlements, "plan_features", no_features)
    shop = await Shop.create(client, roles=True)
    acc, cat = await shop.account(1_000_000), await shop.category()
    _, body = await shop.expense(cat, acc, 100_000)

    rule_sets = await client.get("/api/v1/tax/rule-sets/current", headers=shop.admin)
    document = await client.put(DOC.format(body["id"]), headers=shop.admin, json=HOA_DON)
    no_permission = await client.put(DOC.format(body["id"]), headers=shop.staff, json=HOA_DON)

    for res in (rule_sets, document):
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED"
        assert res.json()["details"] == {"feature": "TAX_EXPORT"}
    assert no_permission.json()["code"] == "PERMISSION_DENIED"       # quyền kiểm trước gói
    assert (await _stored(body["id"]))[0] == "NONE"

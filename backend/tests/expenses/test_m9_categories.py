"""M9 danh mục thu chi: E1-E3 (ADR-M9-0001 D-03, 6.4, 7.3)."""
import asyncio
import unicodedata

import pytest

from tests.expenses.m9_helpers import CATS, Shop, audit_rows, uid
from tests.helpers import db_execute, register_store


@pytest.mark.asyncio
async def test_new_store_has_no_seeded_categories(client):
    shop = await Shop.create(client, roles=False)
    res = await client.get(CATS, headers=shop.admin)
    assert res.status_code == 200
    assert res.json() == {"items": [], "next_cursor": None, "total": 0}  # P-9: không seed


@pytest.mark.asyncio
async def test_create_category_shape_and_audit(client):
    shop = await Shop.create(client, roles=False)
    res = await client.post(CATS, headers={**shop.admin, "X-Device-Id": "dev-m9-1"}, json={
        "name": "  Tiền điện  ", "type": "EXPENSE", "is_tax_deductible": True})
    assert res.status_code == 201, res.text
    body = res.json()
    assert body["name"] == "Tiền điện" and body["type"] == "EXPENSE" and body["status"] == "ACTIVE"
    assert body["is_tax_deductible"] is True and body["created_at"].endswith("Z")
    logs = await audit_rows(body["id"])
    assert len(logs) == 1
    assert (logs[0]["module"], logs[0]["action"], logs[0]["entity"]) == ("EXPENSE_CATEGORY", "CREATE", "ExpenseCategory")
    assert logs[0]["after"] == {"name": "Tiền điện", "type": "EXPENSE", "is_tax_deductible": True}
    assert logs[0]["device_id"] == "dev-m9-1"


@pytest.mark.asyncio
@pytest.mark.parametrize("body", [
    {"name": "", "type": "EXPENSE", "is_tax_deductible": True},
    {"name": "   ", "type": "EXPENSE", "is_tax_deductible": True},
    {"name": "x" * 256, "type": "EXPENSE", "is_tax_deductible": True},
    {"name": "ok", "type": "BAD", "is_tax_deductible": True},
    {"name": "ok", "type": "EXPENSE"},                                   # thiếu is_tax_deductible
    {"name": "ok", "type": "EXPENSE", "is_tax_deductible": True, "id": "x"},  # id máy khách không có
    {"type": "EXPENSE", "is_tax_deductible": True},
])
async def test_create_category_validation(client, body):
    shop = await Shop.create(client, roles=False)
    res = await client.post(CATS, headers=shop.admin, json=body)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_create_category_name_length_boundary(client):
    shop = await Shop.create(client, roles=False)
    assert (await client.post(CATS, headers=shop.admin, json={
        "name": "a" * 255, "type": "EXPENSE", "is_tax_deductible": True})).status_code == 201
    assert (await client.post(CATS, headers=shop.admin, json={
        "name": "a", "type": "OTHER_INCOME", "is_tax_deductible": False})).status_code == 201


@pytest.mark.asyncio
async def test_duplicate_name_case_insensitive_vietnamese_and_nfc(client):
    shop = await Shop.create(client, roles=False)
    first = await shop.category("Điện nước", "EXPENSE")
    for variant in ("điện nước", "ĐIỆN NƯỚC", "  Điện nước  ",
                    unicodedata.normalize("NFD", "Điện nước")):
        res = await client.post(CATS, headers=shop.admin, json={
            "name": variant, "type": "EXPENSE", "is_tax_deductible": False})
        assert res.status_code == 409, variant
        assert res.json()["code"] == "EXPENSE_CATEGORY_NAME_ALREADY_USED"
        assert res.json()["details"] == {"name": unicodedata.normalize("NFC", variant).strip(), "type": "EXPENSE"}
    # cùng tên khác loại: được
    other = await client.post(CATS, headers=shop.admin, json={
        "name": "Điện nước", "type": "OTHER_INCOME", "is_tax_deductible": False})
    assert other.status_code == 201 and other.json()["id"] != first["id"]
    # cửa hàng khác: được
    shop2 = await Shop.create(client, roles=False)
    assert (await client.post(CATS, headers=shop2.admin, json={
        "name": "Điện nước", "type": "EXPENSE", "is_tax_deductible": True})).status_code == 201


@pytest.mark.asyncio
async def test_inactive_category_still_blocks_same_name(client):
    shop = await Shop.create(client, roles=False)
    cat = await shop.category("Thuê mặt bằng")
    assert (await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin, json={"status": "INACTIVE"})).status_code == 200
    res = await client.post(CATS, headers=shop.admin, json={
        "name": "thuê mặt bằng", "type": "EXPENSE", "is_tax_deductible": True})
    assert res.status_code == 409 and res.json()["code"] == "EXPENSE_CATEGORY_NAME_ALREADY_USED"


@pytest.mark.asyncio
async def test_concurrent_create_same_name_exactly_one_wins(client):
    """AC-M9-13: chỉ mục duy nhất ở DB chặn cả khi hai request song song (không kiểm ở tầng ứng dụng)."""
    shop = await Shop.create(client, roles=False)
    body = {"name": "Phí vận chuyển", "type": "EXPENSE", "is_tax_deductible": True}
    results = await asyncio.gather(*[client.post(CATS, headers=shop.admin, json=body) for _ in range(8)])
    codes = sorted(r.status_code for r in results)
    assert codes == [201] + [409] * 7, codes
    assert {r.json()["code"] for r in results if r.status_code == 409} == {"EXPENSE_CATEGORY_NAME_ALREADY_USED"}
    count = (await db_execute("SELECT count(*) FROM expense_categories WHERE store_id = :s", s=shop.store_id))[0][0]
    assert count == 1


@pytest.mark.asyncio
async def test_patch_category_fields_and_audit(client):
    shop = await Shop.create(client, roles=False)
    cat = await shop.category("Tiền điện", deductible=True)
    res = await client.patch(f"{CATS}/{cat['id']}", headers={**shop.admin, "X-Device-Id": "d2"},
                             json={"name": "Điện nước", "is_tax_deductible": False})
    assert res.status_code == 200
    assert res.json()["name"] == "Điện nước" and res.json()["is_tax_deductible"] is False
    assert res.json()["type"] == "EXPENSE"
    logs = await audit_rows(cat["id"])
    upd = [log for log in logs if log["action"] == "UPDATE"]
    assert len(upd) == 1
    assert upd[0]["before"] == {"name": "Tiền điện", "is_tax_deductible": True}
    assert upd[0]["after"] == {"name": "Điện nước", "is_tax_deductible": False}
    assert upd[0]["device_id"] == "d2"
    # status
    res = await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin, json={"status": "INACTIVE"})
    assert res.json()["status"] == "INACTIVE"


@pytest.mark.asyncio
async def test_patch_no_change_is_200_without_audit(client):
    shop = await Shop.create(client, roles=False)
    cat = await shop.category("Giữ nguyên", deductible=True)
    before = len(await audit_rows(cat["id"]))
    res = await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin,
                             json={"name": "Giữ nguyên", "is_tax_deductible": True, "status": "ACTIVE"})
    assert res.status_code == 200
    assert len(await audit_rows(cat["id"])) == before


@pytest.mark.asyncio
@pytest.mark.parametrize("body", [
    {}, {"type": "OTHER_INCOME"}, {"name": "x", "type": "EXPENSE"}, {"name": None}, {"status": "CLOSED"},
    {"name": ""}, {"is_tax_deductible": None},
])
async def test_patch_validation(client, body):
    shop = await Shop.create(client, roles=False)
    cat = await shop.category()
    res = await client.patch(f"{CATS}/{cat['id']}", headers=shop.admin, json=body)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_patch_rename_conflict_and_own_case_change(client):
    shop = await Shop.create(client, roles=False)
    a = await shop.category("Alpha")
    await shop.category("Beta")
    clash = await client.patch(f"{CATS}/{a['id']}", headers=shop.admin, json={"name": "beta"})
    assert clash.status_code == 409 and clash.json()["code"] == "EXPENSE_CATEGORY_NAME_ALREADY_USED"
    own = await client.patch(f"{CATS}/{a['id']}", headers=shop.admin, json={"name": "ALPHA"})
    assert own.status_code == 200 and own.json()["name"] == "ALPHA"


@pytest.mark.asyncio
async def test_category_is_store_scoped_404(client):
    a = await Shop.create(client, roles=False)
    b = await Shop.create(client, roles=False)
    victim = await b.category("Của B")
    res = await client.patch(f"{CATS}/{victim['id']}", headers=a.admin, json={"name": "pwn"})
    assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
    assert (await client.patch(f"{CATS}/{uid()}", headers=a.admin, json={"name": "x"})).status_code == 404
    assert (await client.get(CATS, headers=a.admin)).json()["total"] == 0


@pytest.mark.asyncio
async def test_list_filters_and_keyset_pagination(client):
    shop = await Shop.create(client, roles=False)
    made = []
    for i in range(5):
        made.append(await shop.category(f"C{i}", "EXPENSE" if i % 2 == 0 else "OTHER_INCOME"))
    await client.patch(f"{CATS}/{made[0]['id']}", headers=shop.admin, json={"status": "INACTIVE"})

    only_exp = (await client.get(CATS, headers=shop.admin, params={"type": "EXPENSE"})).json()
    assert only_exp["total"] == 3
    inactive = (await client.get(CATS, headers=shop.admin, params={"status": "INACTIVE"})).json()
    assert [c["id"] for c in inactive["items"]] == [made[0]["id"]]

    seen, cursor = [], None
    for _ in range(10):
        params = {"limit": 2, **({"cursor": cursor} if cursor else {})}
        page = (await client.get(CATS, headers=shop.admin, params=params)).json()
        assert page["total"] == 5 and len(page["items"]) <= 2
        seen += [c["id"] for c in page["items"]]
        cursor = page["next_cursor"]
        if cursor is None:
            break
    assert seen == [c["id"] for c in reversed(made)]  # mới tạo ở đầu, không lặp, không sót

    for bad in ({"limit": 0}, {"limit": 201}, {"type": "X"}, {"status": "X"}, {"cursor": "garbage!"}):
        res = await client.get(CATS, headers=shop.admin, params=bad)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", bad


@pytest.mark.asyncio
async def test_delete_category_is_405(client):
    shop = await Shop.create(client, roles=False)
    cat = await shop.category()
    assert (await client.delete(f"{CATS}/{cat['id']}", headers=shop.admin)).status_code == 405


@pytest.mark.asyncio
async def test_category_permissions_matrix(client):
    """Ghi danh mục: ADMIN hoặc MANAGER có cashbook.write. STAFF được cấp cashbook.write chỉ đọc."""
    shop = await Shop.create(client)
    body = {"name": "PM", "type": "EXPENSE", "is_tax_deductible": True}
    for i, (label, h) in enumerate({"admin": shop.admin, "mgr": shop.mgr}.items()):
        res = await client.post(CATS, headers=h, json={**body, "name": f"PM{i}"})
        assert res.status_code == 201, label
        assert (await client.patch(f"{CATS}/{res.json()['id']}", headers=h, json={"status": "INACTIVE"})).status_code == 200
    cat = await shop.category()
    # STAFF được cấp cashbook.write: đọc được, ghi danh mục bị 403 (kể cả thân sai: 403 thắng 400)
    assert (await client.get(CATS, headers=shop.staff_w)).status_code == 200
    for r in (await client.post(CATS, headers=shop.staff_w, json=body), await client.post(CATS, headers=shop.staff_w, json={}),
              await client.patch(f"{CATS}/{cat['id']}", headers=shop.staff_w, json={"status": "INACTIVE"})):
        assert r.status_code == 403 and r.json()["code"] == "PERMISSION_DENIED"
    for label, h in {"staff": shop.staff, "mgr_revoked": shop.mgr_revoked}.items():
        for r in (await client.post(CATS, headers=h, json=body), await client.get(CATS, headers=h),
                  await client.patch(f"{CATS}/{cat['id']}", headers=h, json={"status": "INACTIVE"})):
            assert r.status_code == 403 and r.json()["code"] == "PERMISSION_DENIED", label
    assert (await client.get(CATS)).status_code == 401
    # STAFF được cấp vẫn lập được phiếu với danh mục do ADMIN tạo
    acc = await shop.account(100)
    res, _ = await shop.expense(cat, acc, 10, headers=shop.staff_w)
    assert res.status_code == 201


@pytest.mark.asyncio
async def test_other_income_category_can_carry_a_tax_group(client):
    """Kế hoạch M10+M11 mục 5: `tax_category_code` chỉ cho danh mục thu khác và phải là nhóm thuế có thật."""
    shop = await Shop.create(client, roles=False)
    res = await client.post(CATS, headers=shop.admin, json={
        "name": "Bán hàng ngoài POS", "type": "OTHER_INCOME", "is_tax_deductible": False,
        "tax_category_code": "DISTRIBUTION_GOODS"})
    assert res.status_code == 201, res.text
    assert res.json()["tax_category_code"] == "DISTRIBUTION_GOODS"
    assert (await audit_rows(res.json()["id"]))[0]["after"]["tax_category_code"] == "DISTRIBUTION_GOODS"

    on_expense = await client.post(CATS, headers=shop.admin, json={
        "name": "Tiền điện", "type": "EXPENSE", "is_tax_deductible": True, "tax_category_code": "DISTRIBUTION_GOODS"})
    assert on_expense.status_code == 400 and on_expense.json()["code"] == "VALIDATION_FAILED"
    unknown = await client.post(CATS, headers=shop.admin, json={
        "name": "Thu lạ", "type": "OTHER_INCOME", "is_tax_deductible": False, "tax_category_code": "NO_SUCH_GROUP"})
    assert unknown.status_code == 422 and unknown.json()["code"] == "TAX_CATEGORY_UNKNOWN"

    plain = await shop.category("Thu khác", "OTHER_INCOME")
    assert plain["tax_category_code"] is None
    patched = await client.patch(f"{CATS}/{plain['id']}", headers=shop.admin,
                                 json={"tax_category_code": "DISTRIBUTION_GOODS"})
    assert patched.status_code == 200 and patched.json()["tax_category_code"] == "DISTRIBUTION_GOODS"
    expense_cat = await shop.category("Chi", "EXPENSE")
    refused = await client.patch(f"{CATS}/{expense_cat['id']}", headers=shop.admin,
                                 json={"tax_category_code": "DISTRIBUTION_GOODS"})
    assert refused.status_code == 400 and refused.json()["code"] == "VALIDATION_FAILED"

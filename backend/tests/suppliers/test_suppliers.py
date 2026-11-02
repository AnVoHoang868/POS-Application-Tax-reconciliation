"""
Module M3: nhà cung cấp (TC-M3-04 .. TC-M3-07).
"""
import pytest
from httpx import AsyncClient

from tests.m3_helpers import (
    register_admin,
    create_staff,
    create_supplier,
    get_supplier,
    create_product,
    receipt_payload,
    create_receipt,
    line,
    pay_debt,
    error_code,
    fetch_rows,
    assert_invariants,
)


@pytest.mark.asyncio
async def test_create_suppliers_with_same_phone(client: AsyncClient):
    """TC-M3-04: SĐT nhà cung cấp không bắt buộc duy nhất (hai NCC có thể dùng chung tổng đài)."""
    admin = await register_admin(client)
    first = await create_supplier(client, admin["headers"], phone="028 3822 1234", email="Sales@ABC.vn")
    second = await create_supplier(client, admin["headers"], phone="02838221234")

    assert first["phone"] == second["phone"] == "02838221234"
    assert first["email"] == "sales@abc.vn"
    assert first["status"] == "ACTIVE"
    assert first["current_debt"] == 0

    bad_phone = await client.post(
        "/api/v1/suppliers", json={"name": "NCC lỗi", "phone": "abc"}, headers=admin["headers"]
    )
    assert bad_phone.status_code == 400
    assert error_code(bad_phone) == "VALIDATION_FAILED"
    blank_name = await client.post("/api/v1/suppliers", json={"name": "   "}, headers=admin["headers"])
    assert blank_name.status_code == 400


@pytest.mark.asyncio
async def test_list_filters_and_detail(client: AsyncClient):
    admin = await register_admin(client)
    in_debt = await create_supplier(client, admin["headers"], name="Công ty Sữa Miền Nam", phone="0901112233")
    no_debt = await create_supplier(client, admin["headers"], name="Đại lý Nước Giải Khát")
    product = await create_product(client, admin["headers"])
    receipt = await create_receipt(
        client,
        admin["headers"],
        receipt_payload(in_debt["id"], [line(product["id"], "10.000", 50_000)], due_date="2099-01-01"),
    )

    by_name = (await client.get("/api/v1/suppliers?q=sữa", headers=admin["headers"])).json()
    assert [s["id"] for s in by_name["items"]] == [in_debt["id"]]
    by_phone = (await client.get("/api/v1/suppliers?q=0901112233", headers=admin["headers"])).json()
    assert [s["id"] for s in by_phone["items"]] == [in_debt["id"]]

    with_debt = (await client.get("/api/v1/suppliers?has_debt=true", headers=admin["headers"])).json()
    assert [s["id"] for s in with_debt["items"]] == [in_debt["id"]]
    assert with_debt["items"][0]["current_debt"] == 500_000
    without_debt = (await client.get("/api/v1/suppliers?has_debt=false", headers=admin["headers"])).json()
    assert [s["id"] for s in without_debt["items"]] == [no_debt["id"]]

    detail = await get_supplier(client, admin["headers"], in_debt["id"])
    assert detail["current_debt"] == 500_000
    assert [r["receipt_code"] for r in detail["recent_receipts"]] == [receipt["receipt_code"]]
    assert len(detail["open_debts"]) == 1
    assert detail["open_debts"][0]["remain_amount"] == 500_000
    assert detail["open_debts"][0]["due_date"] == "2099-01-01"

    patch = await client.patch(
        f"/api/v1/suppliers/{no_debt['id']}",
        json={"address": "12 Lê Lợi", "note": "Giao hàng thứ 2"},
        headers=admin["headers"],
    )
    assert patch.status_code == 200
    assert patch.json()["address"] == "12 Lê Lợi"
    cleared = await client.patch(
        f"/api/v1/suppliers/{no_debt['id']}", json={"note": None}, headers=admin["headers"]
    )
    assert cleared.json()["note"] is None
    assert cleared.json()["address"] == "12 Lê Lợi"


@pytest.mark.asyncio
async def test_inactivate_supplier_with_debt(client: AsyncClient):
    """TC-M3-05: chuyển INACTIVE được cả khi còn nợ; NCC INACTIVE không lập được phiếu mới."""
    admin = await register_admin(client)
    supplier = await create_supplier(client, admin["headers"])
    product = await create_product(client, admin["headers"])
    await create_receipt(
        client, admin["headers"], receipt_payload(supplier["id"], [line(product["id"], "60.000", 100_000)])
    )

    res = await client.patch(
        f"/api/v1/suppliers/{supplier['id']}", json={"status": "INACTIVE"}, headers=admin["headers"]
    )
    assert res.status_code == 200
    assert res.json()["status"] == "INACTIVE"
    assert res.json()["current_debt"] == 6_000_000

    active = (await client.get("/api/v1/suppliers?status=ACTIVE", headers=admin["headers"])).json()
    assert supplier["id"] not in [s["id"] for s in active["items"]]

    blocked = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], [line(product["id"], "1.000", 1_000)]),
        headers=admin["headers"],
    )
    assert blocked.status_code == 422
    assert error_code(blocked) == "SUPPLIER_INACTIVE"

    reactivated = await client.patch(
        f"/api/v1/suppliers/{supplier['id']}", json={"status": "ACTIVE"}, headers=admin["headers"]
    )
    assert reactivated.json()["status"] == "ACTIVE"
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_soft_delete_rules(client: AsyncClient):
    """TC-M3-06: xóa mềm chỉ cho NCC tạo nhầm (không nợ, không có phiếu COMPLETED)."""
    admin = await register_admin(client)
    product = await create_product(client, admin["headers"])

    supplier = await create_supplier(client, admin["headers"])
    receipt = await create_receipt(
        client, admin["headers"], receipt_payload(supplier["id"], [line(product["id"], "2.000", 50_000)])
    )

    has_debt = await client.delete(f"/api/v1/suppliers/{supplier['id']}", headers=admin["headers"])
    assert has_debt.status_code == 422
    assert error_code(has_debt) == "SUPPLIER_HAS_DEBT"

    # Trả hết nợ (M7): hết nợ nhưng vẫn còn phiếu nhập hoàn tất
    detail = (await client.get(f"/api/v1/import-receipts/{receipt['id']}", headers=admin["headers"])).json()
    await pay_debt(client, admin["headers"], detail["debt"]["id"], 100_000)
    has_receipts = await client.delete(f"/api/v1/suppliers/{supplier['id']}", headers=admin["headers"])
    assert has_receipts.status_code == 422
    assert error_code(has_receipts) == "SUPPLIER_HAS_RECEIPTS"

    # NCC tạo nhầm, chưa giao dịch: xóa được và biến mất khỏi danh sách
    mistake = await create_supplier(client, admin["headers"])
    deleted = await client.delete(f"/api/v1/suppliers/{mistake['id']}", headers=admin["headers"])
    assert deleted.status_code == 204
    listed = (await client.get("/api/v1/suppliers", headers=admin["headers"])).json()
    assert mistake["id"] not in [s["id"] for s in listed["items"]]
    gone = await client.get(f"/api/v1/suppliers/{mistake['id']}", headers=admin["headers"])
    assert gone.status_code == 404
    assert error_code(gone) == "NOT_FOUND"

    # NCC chỉ có phiếu đã hủy: xóa được
    cancelled_only = await create_supplier(client, admin["headers"])
    r = await create_receipt(
        client, admin["headers"], receipt_payload(cancelled_only["id"], [line(product["id"], "1.000", 10_000)])
    )
    cancel = await client.post(
        f"/api/v1/import-receipts/{r['id']}/cancel", json={"reason": "Lập nhầm"}, headers=admin["headers"]
    )
    assert cancel.status_code == 200
    deleted2 = await client.delete(f"/api/v1/suppliers/{cancelled_only['id']}", headers=admin["headers"])
    assert deleted2.status_code == 204
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_store_isolation(client: AsyncClient):
    """TC-M3-07: NCC, phiếu nhập, sản phẩm của cửa hàng khác đều không truy cập được."""
    admin_a = await register_admin(client)
    admin_b = await register_admin(client)
    supplier_a = await create_supplier(client, admin_a["headers"])
    product_a = await create_product(client, admin_a["headers"])
    receipt_a = await create_receipt(
        client, admin_a["headers"], receipt_payload(supplier_a["id"], [line(product_a["id"], "1.000", 1_000)])
    )

    for res in (
        await client.get(f"/api/v1/suppliers/{supplier_a['id']}", headers=admin_b["headers"]),
        await client.patch(f"/api/v1/suppliers/{supplier_a['id']}", json={"name": "X"}, headers=admin_b["headers"]),
        await client.delete(f"/api/v1/suppliers/{supplier_a['id']}", headers=admin_b["headers"]),
        await client.get(f"/api/v1/import-receipts/{receipt_a['id']}", headers=admin_b["headers"]),
        await client.post(
            f"/api/v1/import-receipts/{receipt_a['id']}/cancel", json={"reason": "x"}, headers=admin_b["headers"]
        ),
    ):
        assert res.status_code == 404
        assert error_code(res) == "NOT_FOUND"

    listed = (await client.get("/api/v1/suppliers", headers=admin_b["headers"])).json()
    assert listed["total"] == 0

    # Store B dùng NCC của A → NOT_FOUND; dùng sản phẩm của A → dòng không hợp lệ
    supplier_b = await create_supplier(client, admin_b["headers"])
    foreign_supplier = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier_a["id"], [line(product_a["id"], "1.000", 1_000)]),
        headers=admin_b["headers"],
    )
    assert foreign_supplier.status_code == 404
    foreign_product = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier_b["id"], [line(product_a["id"], "1.000", 1_000)]),
        headers=admin_b["headers"],
    )
    assert foreign_product.status_code == 422
    assert error_code(foreign_product) == "IMPORT_LINE_INVALID_PRODUCT"


@pytest.mark.asyncio
async def test_supplier_permissions(client: AsyncClient):
    """Xem NCC: import.create hoặc debt.pay; ghi: chỉ import.create."""
    admin = await register_admin(client)
    staff = await create_staff(client, admin["headers"])
    payer = await create_staff(client, admin["headers"], role="MANAGER", revoke=["import.create"])
    supplier = await create_supplier(client, admin["headers"])

    staff_list = await client.get("/api/v1/suppliers", headers=staff["headers"])
    assert staff_list.status_code == 403
    assert error_code(staff_list) == "PERMISSION_DENIED"

    payer_list = await client.get("/api/v1/suppliers", headers=payer["headers"])
    assert payer_list.status_code == 200
    payer_detail = await client.get(f"/api/v1/suppliers/{supplier['id']}", headers=payer["headers"])
    assert payer_detail.status_code == 200
    payer_patch = await client.patch(
        f"/api/v1/suppliers/{supplier['id']}", json={"note": "x"}, headers=payer["headers"]
    )
    assert payer_patch.status_code == 403


@pytest.mark.asyncio
async def test_phone_digits_are_ascii(client: AsyncClient):
    """Chữ số toàn độ rộng (bàn phím IME) được đổi về ASCII; chữ số Unicode khác bị từ chối."""
    admin = await register_admin(client)
    h = admin["headers"]
    fullwidth = await create_supplier(client, h, phone="\uff10\uff19\uff10\uff11\uff12\uff13\uff14\uff15\uff16\uff17")
    assert fullwidth["phone"] == "0901234567"
    found = await client.get("/api/v1/suppliers", params={"q": "0901"}, headers=h)
    assert [s["id"] for s in found.json()["items"]] == [fullwidth["id"]]

    arabic_indic = await client.post(
        "/api/v1/suppliers", json={"name": "NCC số Ả Rập", "phone": "\u0660\u0669\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667"},
        headers=h,
    )
    assert arabic_indic.status_code == 400
    assert error_code(arabic_indic) == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_text_fields_and_patch_audit(client: AsyncClient):
    """address / note: tạo và sửa chuẩn hóa như nhau (bỏ khoảng trắng, rỗng → null); PATCH không đổi gì thì không ghi."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h, address="   ", note="  x  ")
    assert (supplier["address"], supplier["note"]) == (None, "x")

    res = await client.patch(f"/api/v1/suppliers/{supplier['id']}", json={"address": "", "note": "  y  "}, headers=h)
    assert res.status_code == 200, res.text
    assert (res.json()["address"], res.json()["note"]) == (None, "y")

    async def audit_rows():
        return await fetch_rows(
            "SELECT changes_summary FROM audit_logs WHERE target_entity = 'Supplier' AND target_id = :sid "
            "AND action_type = 'UPDATE' ORDER BY id",
            sid=str(supplier["id"]),
        )

    # address đã là null nên "" không phải thay đổi: chỉ ghi trường thật sự đổi
    assert [r.changes_summary for r in await audit_rows()] == [
        f"Cập nhật nhà cung cấp '{supplier['name']}' (các trường: note)",
    ]
    # Chỉ trường thật sự đổi mới được ghi; gửi lại giá trị cũ / name null thì không ghi, không đổi updated_at
    before = res.json()["updated_at"]
    noop = await client.patch(f"/api/v1/suppliers/{supplier['id']}", json={"name": None, "note": "y "}, headers=h)
    assert noop.status_code == 200, noop.text
    assert noop.json()["updated_at"] == before
    assert len(await audit_rows()) == 1


@pytest.mark.asyncio
async def test_search_treats_wildcards_literally(client: AsyncClient):
    admin = await register_admin(client)
    h = admin["headers"]
    percent = await create_supplier(client, h, name="Kho 100%")
    await create_supplier(client, h, name="Nhà phân phối 1001")
    backslash = await create_supplier(client, h, name="Kho A\\B")

    async def search(q: str) -> list:
        res = await client.get("/api/v1/suppliers", params={"q": q}, headers=h)
        assert res.status_code == 200, res.text
        return [s["id"] for s in res.json()["items"]]

    assert await search("100%") == [percent["id"]]
    assert await search("_") == []
    assert await search("%") == [percent["id"]]
    assert await search("A\\B") == [backslash["id"]]


@pytest.mark.asyncio
async def test_supplier_id_must_be_uuid(client: AsyncClient):
    """id không phải UUID → 400 VALIDATION_FAILED (không phải 500); UUID không tồn tại → 404."""
    admin = await register_admin(client)
    h = admin["headers"]
    for res in (
        await client.get("/api/v1/suppliers/123", headers=h),
        await client.patch("/api/v1/suppliers/123", json={"note": "x"}, headers=h),
        await client.delete("/api/v1/suppliers/123", headers=h),
        await client.get("/api/v1/import-receipts", params={"supplier_id": "abc"}, headers=h),
        await client.get("/api/v1/supplier-debts", params={"supplier_id": "abc"}, headers=h),
    ):
        assert res.status_code == 400, res.text
        assert error_code(res) == "VALIDATION_FAILED"
    missing = "018f0000-0000-7000-8000-000000000000"
    assert (await client.get(f"/api/v1/suppliers/{missing}", headers=h)).status_code == 404

"""QA M2 (2026-10-27): ca kiểm thử bổ sung cho nhánh chưa phủ của products/service.py, media.py.

Chỉ thêm case; không sửa code nghiệp vụ. Kỳ vọng lấy từ ROADMAP 5/6.2 và SYSTEM_SPECIFICATION 2.1.
"""
import asyncio
import io
import uuid
from decimal import Decimal
from types import SimpleNamespace

import pytest
from httpx import AsyncClient
from PIL import Image

from app.core.config import settings
from app.modules.products.schemas import ProductCreate
from app.modules.products.service import _same_request, combo_available, combo_cost
from app.services import media
from tests.helpers import db_execute, register_store

API = "/api/v1/products"
CATS = "/api/v1/categories"


async def mk(client, headers, **kw):
    body = {"name": f"SP {uuid.uuid4().hex[:6]}", "selling_price": 10000, **kw}
    res = await client.post(API, headers=headers, json=body)
    assert res.status_code in (200, 201), res.text
    return res.json()


async def set_stock(product_id, store_id, qty, cost=0):
    await db_execute(
        "INSERT INTO stock_movements (id, store_id, product_id, movement_type, quantity, balance_after, "
        "unit_cost, ref_type, occurred_at) VALUES (gen_random_uuid(), :s, :p, 'ADJUST_IN', :q, :q, :c, 'TEST', now())",
        s=store_id, p=product_id, q=qty, c=cost)
    await db_execute("UPDATE products SET stock_quantity = :q WHERE id = :p", q=qty, p=product_id)


def jpeg_bytes(size=(64, 64)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", size, (30, 120, 200)).save(buf, "JPEG")
    return buf.getvalue()


# ---------------------------------------------------------------- hộp trắng: hàm thuần
def _prod(**kw):
    base = dict(name="A", sku="S1", barcode="B1", selling_price=100, product_type="GOODS", purchase_price=50)
    base.update(kw)
    return SimpleNamespace(**base, store_id=None)


def _pc(**kw):
    body = {"name": "A", "selling_price": 100, "product_type": "GOODS", "purchase_price": 50,
            "sku": "S1", "barcode": "B1"}
    body.update(kw)
    return ProductCreate(**body)


@pytest.mark.asyncio
async def test_m2_br_prd_04_same_request_each_field_branch():
    """Nhánh của _same_request: lệch từng trường thì không coi là cùng yêu cầu (idempotency, mục 4.1)."""
    ex = _prod()
    assert _same_request(ex, _pc(), 50) is True
    assert _same_request(ex, _pc(name="B"), 50) is False
    assert _same_request(ex, _pc(selling_price=101), 50) is False
    assert _same_request(ex, _pc(product_type="SERVICE", track_warranty=False), 50) is False
    assert _same_request(ex, _pc(), 49) is False  # giá nhập đã ghi khác
    assert _same_request(ex, _pc(sku="S2"), 50) is False
    assert _same_request(ex, _pc(barcode="B2"), 50) is False
    # SKU/barcode bỏ trống trong yêu cầu thì không so
    assert _same_request(ex, _pc(sku=None, barcode=None), 50) is True
    assert _same_request(ex, _pc(sku="  ", barcode="  "), 50) is True


def test_m2_br_prd_06_combo_available_and_cost_pure():
    """Tồn khả dụng combo = min(floor(tồn/SL)) bỏ qua dịch vụ; giá vốn combo = Σ SL × giá vốn (BR-PRD-06)."""
    empty = SimpleNamespace(product_type="COMBO", combo_components=[])
    assert combo_available(empty) == Decimal("0")
    assert combo_available(SimpleNamespace(product_type="GOODS")) is None
    svc = SimpleNamespace(is_inventory_tracked=False, stock_quantity=Decimal("0"), average_cost=10)
    only_svc = SimpleNamespace(product_type="COMBO", combo_components=[
        SimpleNamespace(component=svc, quantity=Decimal("1"))])
    assert combo_available(only_svc) is None
    none_comp = SimpleNamespace(product_type="COMBO", combo_components=[SimpleNamespace(component=None, quantity=Decimal("1"))])
    assert combo_available(none_comp) is None
    a = SimpleNamespace(is_inventory_tracked=True, stock_quantity=Decimal("7"), average_cost=100)
    b = SimpleNamespace(is_inventory_tracked=True, stock_quantity=Decimal("4"), average_cost=30)
    combo = SimpleNamespace(product_type="COMBO", combo_components=[
        SimpleNamespace(component=a, quantity=Decimal("2")),   # floor(7/2)=3
        SimpleNamespace(component=b, quantity=Decimal("1.5")),  # floor(4/1.5)=2
        SimpleNamespace(component=svc, quantity=Decimal("1")),  # bỏ qua
    ])
    assert combo_available(combo) == Decimal("2")
    negative = SimpleNamespace(product_type="COMBO", combo_components=[
        SimpleNamespace(component=SimpleNamespace(is_inventory_tracked=True, stock_quantity=Decimal("-1"),
                                                  average_cost=0), quantity=Decimal("1"))])
    assert combo_available(negative) == Decimal("0")  # không âm
    assert combo_cost(SimpleNamespace(combo_components=[
        SimpleNamespace(component=None, quantity=Decimal("1")),
        SimpleNamespace(component=a, quantity=Decimal("2")),
        SimpleNamespace(component=b, quantity=Decimal("1.5")),
    ])) == 245  # 2×100 + 1,5×30


def test_m2_r10_compress_image_branches(monkeypatch):
    """Nhánh media.compress_image: quá 10 MB, không phải ảnh, GIF, và nén vẫn vượt giới hạn."""
    from app.core.errors import AppError
    with pytest.raises(AppError) as e:
        media.compress_image(b"0" * (settings.PRODUCT_IMAGE_MAX_UPLOAD_BYTES + 1))
    assert e.value.code == "IMAGE_TOO_LARGE" and e.value.status_code == 413
    with pytest.raises(AppError) as e:
        media.compress_image(b"khong phai anh")
    assert e.value.code == "IMAGE_INVALID" and e.value.status_code == 422
    buf = io.BytesIO()
    Image.new("RGB", (8, 8)).save(buf, "GIF")
    with pytest.raises(AppError) as e:
        media.compress_image(buf.getvalue())
    assert e.value.code == "IMAGE_INVALID"
    monkeypatch.setattr(settings, "PRODUCT_IMAGE_MAX_BYTES", 10)
    with pytest.raises(AppError) as e:
        media.compress_image(jpeg_bytes((300, 300)))
    assert e.value.code == "IMAGE_TOO_LARGE" and e.value.status_code == 413


def test_m2_r10_two_mb_boundary_inclusive(monkeypatch):
    """BVA 2 MB sau nén: đúng bằng giới hạn được nhận (<=), vượt 1 byte thì hạ mức nén."""
    raw = jpeg_bytes((1200, 900))
    monkeypatch.setattr(settings, "PRODUCT_IMAGE_MAX_BYTES", 2 * 1024 * 1024)
    first = media.compress_image(raw)
    size = len(first)
    assert size <= 2 * 1024 * 1024
    monkeypatch.setattr(settings, "PRODUCT_IMAGE_MAX_BYTES", size)
    assert media.compress_image(raw) == first  # đúng biên: nhận ngay ở mức nén đầu
    monkeypatch.setattr(settings, "PRODUCT_IMAGE_MAX_BYTES", size - 1)
    from app.core.errors import AppError
    try:
        smaller = media.compress_image(raw)
    except AppError as e:  # không mức nén nào đủ nhỏ: phải báo 413, không trả tệp vượt giới hạn
        assert e.code == "IMAGE_TOO_LARGE" and e.status_code == 413
    else:
        assert len(smaller) <= size - 1


def test_m2_r10_delete_missing_image_file_is_silent():
    media.delete_product_image_file("http://other-host/x.webp")  # không thuộc MEDIA_URL: bỏ qua
    prefix = settings.MEDIA_URL.rstrip("/") + "/"
    media.delete_product_image_file(prefix + "products/none/none/none.webp")  # không có tệp: bỏ qua


def test_m2_limits_match_spec():
    assert settings.PRODUCT_IMAGE_MAX_COUNT == 5
    assert settings.PRODUCT_IMAGE_MAX_BYTES == 2 * 1024 * 1024
    assert settings.PRODUCT_IMAGE_MAX_UPLOAD_BYTES == 10 * 1024 * 1024


# ---------------------------------------------------------------- tích hợp (DB thật)
@pytest.mark.asyncio
async def test_m2_br_prd_04_patch_sku_and_barcode_branches(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    a = await mk(client, h, sku="SKU-A", barcode="BC-A")
    b = await mk(client, h, sku="SKU-B", barcode="BC-B")
    r = await client.patch(f"{API}/{b['id']}", headers=h, json={"sku": "SKU-A"})
    assert r.status_code == 409 and r.json()["code"] == "SKU_ALREADY_USED"
    r = await client.patch(f"{API}/{b['id']}", headers=h, json={"sku": "   "})
    assert r.status_code == 400 and r.json()["code"] == "VALIDATION_FAILED"
    r = await client.patch(f"{API}/{b['id']}", headers=h, json={"sku": "SKU-B"})  # không đổi
    assert r.status_code == 200
    r = await client.patch(f"{API}/{b['id']}", headers=h, json={"barcode": "BC-A"})
    assert r.status_code == 409 and r.json()["code"] == "BARCODE_ALREADY_USED"
    r = await client.patch(f"{API}/{b['id']}", headers=h, json={"barcode": "BC-B"})  # không đổi
    assert r.status_code == 200
    r = await client.patch(f"{API}/{b['id']}", headers=h, json={"barcode": ""})
    assert r.status_code == 200 and r.json()["barcode"] is None
    r = await client.patch(f"{API}/{a['id']}", headers=h, json={"barcode": None})
    assert r.status_code == 200 and r.json()["barcode"] is None


@pytest.mark.asyncio
async def test_m2_r8_r9_patch_tax_category_and_category_null(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    p = await mk(client, h)
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"tax_category_code": "NOPE"})
    assert r.status_code == 422 and r.json()["code"] == "TAX_CATEGORY_UNKNOWN"
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"tax_category_code": "DISTRIBUTION_GOODS"})
    assert r.status_code == 200
    c = await client.post(CATS, headers=h, json={"name": "Nhom A"})
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"category_id": c.json()["id"]})
    assert r.status_code == 200 and r.json()["category_id"] == c.json()["id"]
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"category_id": None})
    assert r.status_code == 200 and r.json()["category_id"] is None
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"unit": "   ", "min_stock_alert": "3", "name": "  Moi  "})
    assert r.status_code == 200
    body = r.json()
    assert body["unit"] == "cái" and body["name"] == "Moi" and float(body["min_stock_alert"]) == 3


@pytest.mark.asyncio
async def test_m2_r3_type_change_branches(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    g = await mk(client, h, sku="G-1")
    c = await mk(client, h, product_type="COMBO", sku="C-1")
    # G là thành phần combo nên không đổi sang COMBO
    r = await client.put(f"{API}/{c['id']}/combo", headers=h, json={"components": [{"product_id": g["id"], "quantity": 1}]})
    assert r.status_code == 200
    r = await client.patch(f"{API}/{g['id']}", headers=h, json={"product_type": "COMBO"})
    assert r.status_code == 409 and r.json()["code"] == "PRODUCT_TYPE_LOCKED"
    # combo -> GOODS khi chưa có sổ kho: xóa thành phần
    r = await client.patch(f"{API}/{c['id']}", headers=h, json={"product_type": "GOODS"})
    assert r.status_code == 200
    assert r.json()["components"] == []
    # GOODS có bảo hành + hạn -> SERVICE: tự tắt cờ
    w = await mk(client, h, track_warranty=True, warranty_days=30, sku="W-1")
    r = await client.patch(f"{API}/{w['id']}", headers=h, json={"product_type": "SERVICE"})
    assert r.status_code == 200
    assert r.json()["track_warranty"] is False and r.json()["warranty_days"] == 0
    # SERVICE -> GOODS, giữ cờ được yêu cầu tường minh
    r = await client.patch(f"{API}/{w['id']}", headers=h,
                           json={"product_type": "GOODS", "track_warranty": True, "warranty_days": 15})
    assert r.status_code == 200 and r.json()["track_warranty"] is True and r.json()["warranty_days"] == 15


@pytest.mark.asyncio
async def test_m2_r4_warranty_and_expiry_switches(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    p = await mk(client, h)
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"track_warranty": True, "warranty_days": 10})
    assert r.status_code == 200 and r.json()["warranty_days"] == 10
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"warranty_days": 20})
    assert r.status_code == 200 and r.json()["warranty_days"] == 20
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"track_warranty": False})
    assert r.status_code == 200 and r.json()["warranty_days"] == 0
    # tắt cờ khi có tồn: được phép; bật lại khi còn tồn: bị chặn
    await set_stock(p["id"], o["store_id"], 4)
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"track_expiry": False})
    assert r.status_code == 200
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"track_expiry": True})
    assert r.status_code == 409 and r.json()["code"] == "STATE_CONFLICT"


@pytest.mark.asyncio
async def test_m2_r3_combo_set_branches(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    c = await mk(client, h, product_type="COMBO")
    ghost = str(uuid.uuid4())
    r = await client.put(f"{API}/{ghost}/combo", headers=h, json={"components": [{"product_id": c["id"], "quantity": 1}]})
    assert r.status_code == 404
    other_store = await register_store(client)
    foreign = await mk(client, other_store["headers"])
    r = await client.put(f"{API}/{c['id']}/combo", headers=h, json={"components": [{"product_id": foreign["id"], "quantity": 1}]})
    assert r.status_code == 422 and r.json()["code"] == "COMBO_INVALID_COMPONENT"
    # thành phần đã xóa mềm không hợp lệ
    d = await mk(client, h)
    await client.delete(f"{API}/{d['id']}", headers=h)
    r = await client.put(f"{API}/{c['id']}/combo", headers=h, json={"components": [{"product_id": d["id"], "quantity": 1}]})
    assert r.status_code == 422 and r.json()["code"] == "COMBO_INVALID_COMPONENT"
    # thành phần là combo khác
    c2 = await mk(client, h, product_type="COMBO")
    r = await client.put(f"{API}/{c['id']}/combo", headers=h, json={"components": [{"product_id": c2["id"], "quantity": 1}]})
    assert r.status_code == 422 and r.json()["code"] == "COMBO_INVALID_COMPONENT"


@pytest.mark.asyncio
async def test_m2_br_prd_08_delete_and_restore_branches(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    r = await client.delete(f"{API}/{uuid.uuid4()}", headers=h)
    assert r.status_code == 404
    r = await client.post(f"{API}/{uuid.uuid4()}/restore", headers=h)
    assert r.status_code == 404
    p = await mk(client, h, sku="R-1", barcode="RB-1")
    r = await client.post(f"{API}/{p['id']}/restore", headers=h)  # chưa xóa: trả về nguyên trạng
    assert r.status_code == 200 and r.json()["id"] == p["id"]
    await client.delete(f"{API}/{p['id']}", headers=h)
    await mk(client, h, sku="R-1", barcode="RB-1")  # dùng lại mã sau khi xóa mềm
    r = await client.post(f"{API}/{p['id']}/restore", headers=h)
    assert r.status_code == 409 and r.json()["code"] == "SKU_ALREADY_USED"


@pytest.mark.asyncio
async def test_m2_sku_auto_skips_taken_candidate(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    await mk(client, h, sku="SP000002")
    a = await mk(client, h)
    b = await mk(client, h)
    assert a["sku"] == "SP000003"  # SP000002 đã bị dùng: bỏ qua ứng viên đã có
    assert b["sku"] == "SP000004"


@pytest.mark.asyncio
async def test_m2_r10_images_primary_and_delete_branches(client: AsyncClient, monkeypatch):
    o = await register_store(client)
    h = o["headers"]
    p = await mk(client, h)
    ids = []
    for _ in range(3):
        r = await client.post(f"{API}/{p['id']}/images", headers=h,
                              files={"file": ("a.jpg", jpeg_bytes(), "image/jpeg")})
        assert r.status_code == 201
        ids.append(r.json()["image_id"])
    r = await client.delete(f"{API}/{p['id']}/images/{ids[1]}", headers=h)  # không phải ảnh chính
    assert r.status_code == 204
    r = await client.get(f"{API}/{p['id']}", headers=h)
    primaries = [i for i in r.json()["images"] if i["is_primary"]]
    assert len(primaries) == 1 and str(primaries[0]["id"]) == ids[0]
    r = await client.delete(f"{API}/{p['id']}/images/{uuid.uuid4()}", headers=h)
    assert r.status_code == 404


@pytest.mark.asyncio
async def test_m2_category_branches(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    r = await client.post(CATS, headers=h, json={"name": "   "})
    assert r.status_code == 400
    a = await client.post(CATS, headers=h, json={"name": "Alpha"})
    b = await client.post(CATS, headers=h, json={"name": "Beta"})
    aid, bid = a.json()["id"], b.json()["id"]
    r = await client.patch(f"{CATS}/{aid}", headers=h, json={"name": "beta"})
    assert r.status_code == 409 and r.json()["code"] == "CATEGORY_NAME_ALREADY_USED"
    r = await client.patch(f"{CATS}/{aid}", headers=h, json={"name": "alpha"})  # đổi hoa thường của chính nó
    assert r.status_code == 200
    r = await client.patch(f"{CATS}/{aid}", headers=h, json={"name": "   "})
    assert r.status_code == 400
    r = await client.patch(f"{CATS}/{aid}", headers=h, json={"description": "mo ta", "status": "INACTIVE"})
    assert r.status_code == 200 and r.json()["status"] == "INACTIVE"
    r = await client.patch(f"{CATS}/{uuid.uuid4()}", headers=h, json={"name": "x"})
    assert r.status_code == 404
    r = await client.delete(f"{CATS}/{uuid.uuid4()}", headers=h)
    assert r.status_code == 404
    r = await client.delete(f"{CATS}/{bid}", headers=h)
    assert r.status_code == 204


@pytest.mark.asyncio
async def test_m2_sync_naive_timestamp_and_deleted_category(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    r = await client.get("/api/v1/sync/catalog?updated_since=2020-01-01T00:00:00", headers=h)
    assert r.status_code == 200 and "server_time" in r.json()
    c = await client.post(CATS, headers=h, json={"name": "Tam"})
    r = await client.get("/api/v1/sync/catalog", headers=h)
    t0 = r.json()["server_time"]
    await client.delete(f"{CATS}/{c.json()['id']}", headers=h)
    r = await client.get(f"/api/v1/sync/catalog?updated_since={t0}", headers=h)
    assert c.json()["id"] in r.json()["deleted_category_ids"]


@pytest.mark.asyncio
async def test_m2_stock_movements_date_branches(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    p = await mk(client, h)
    await set_stock(p["id"], o["store_id"], 2, cost=7)
    r = await client.get(f"{API}/{p['id']}/stock-movements?from=2026-01-01&to=2026-12-31", headers=h)
    assert r.status_code == 200 and r.json()["total"] == 1
    r = await client.get(f"{API}/{p['id']}/stock-movements?movement_type=ADJUST_IN&limit=1", headers=h)
    assert r.status_code == 200 and r.json()["total"] == 1
    r = await client.get(f"{API}/{uuid.uuid4()}/stock-movements", headers=h)
    assert r.status_code == 404


@pytest.mark.asyncio
async def test_m2_concurrent_same_barcode_one_wins(client: AsyncClient):
    """EG-05: tạo song song cùng barcode khác id, đúng một yêu cầu thành công (IntegrityError ở tầng DB)."""
    o = await register_store(client)
    h = o["headers"]
    bc = f"RACE-{uuid.uuid4().hex[:6]}"
    async def one(i):
        return await client.post(API, headers=h, json={"name": f"R{i}", "selling_price": 100, "barcode": bc})
    res = await asyncio.gather(*[one(i) for i in range(4)])
    codes = sorted(r.status_code for r in res)
    assert codes.count(201) == 1 and all(c in (201, 409) for c in codes), codes

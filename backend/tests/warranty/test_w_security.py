"""M6: quyền, xác thực, chỉ đọc, gói, dữ liệu nhạy cảm (AC-M6-18, 19, 45..52, BR-M6-01, 17, 18)."""
import json
import time
import uuid
from datetime import timedelta

import pytest

from app.core.config import settings
from tests.helpers import create_staff, db_execute, login
from tests.warranty.w_helpers import (
    API, CUSTOMER_KEYS, ITEM_KEYS, NOW, SEARCH, Shop, at_vn, bulk_devices, freeze, sensitive_hits, uid,
)

pytestmark = pytest.mark.asyncio


def endpoints(detail_id=None, q="SN-1"):
    return [(SEARCH, {"q": q}), (API, {}), (f"{API}/{detail_id or uid()}", {})]


async def populated(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client)
    p = await shop.product("Máy ảnh")
    k = await shop.customer("Khách nhạy cảm", "0912345678")
    d = await shop.device("SN-1", p, customer_id=k["id"], code="HD-SEC-1", created_by=shop.staff_id)
    return shop, d


# ------------------------------------------------------------------ AC-M6-18, 19: STAFF thấy toàn cửa hàng
@pytest.mark.parametrize("role", ["ADMIN", "MANAGER", "STAFF"])
async def test_every_sale_create_role_sees_whole_store_even_other_staffs_sales(client, monkeypatch, role):
    shop, d = await populated(client, monkeypatch)
    # máy do STAFF 1 bán; người gọi là từng vai trò, gồm STAFF 2
    headers = {"ADMIN": shop.admin, "MANAGER": shop.mgr, "STAFF": shop.staff2}[role]
    for q in ("SN-1", "0912345678", "HD-SEC-1"):
        res = await client.get(SEARCH, params={"q": q}, headers=headers)
        assert res.status_code == 200 and [i["invoice_detail_id"] for i in res.json()["items"]] == [d["id"]], q
    assert [i["invoice_detail_id"] for i in (await client.get(API, headers=headers)).json()["items"]] == [d["id"]]
    assert (await client.get(f"{API}/{d['id']}", headers=headers)).status_code == 200


async def test_staff_still_cannot_open_other_staffs_invoice_in_pos(client, monkeypatch):
    shop, d = await populated(client, monkeypatch)
    res = await client.get(f"/api/v1/pos/invoices/{d['invoice_id']}", headers=shop.staff2)
    assert res.status_code == 404  # M5 không đổi (AC-M6-19)


# ------------------------------------------------------------------ AC-M6-47: thiếu cờ sale.create
async def test_missing_sale_create_is_403_on_all_endpoints_and_beats_400(client, monkeypatch):
    shop, d = await populated(client, monkeypatch)
    for url, params in endpoints(d["id"]):
        res = await client.get(url, params=params, headers=shop.no_sale)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", url
    # 403 thắng 400: tham số sai nhưng không có quyền
    for url, params in ((SEARCH, {}), (SEARCH, {"q": "a\x00"}), (API, {"status": "bad", "limit": 0, "from": "x"}),
                        (f"{API}/not-a-uuid", {})):
        res = await client.get(url, params=params, headers=shop.no_sale)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (url, params)


@pytest.mark.parametrize("role", ["ADMIN", "MANAGER", "STAFF"])
async def test_default_roles_get_2xx_on_all_endpoints(client, monkeypatch, role):
    shop, d = await populated(client, monkeypatch)
    headers = {"ADMIN": shop.admin, "MANAGER": shop.mgr, "STAFF": shop.staff}[role]
    for url, params in endpoints(d["id"]):
        res = await client.get(url, params=params, headers=headers)
        assert res.status_code == 200, (role, url, res.text)


# ------------------------------------------------------------------ AC-M6-46, 48: xác thực
async def test_no_token_and_bad_tokens_are_401(client):
    for url, params in endpoints():
        for headers in ({}, {"Authorization": "Bearer abc.def.ghi"}, {"Authorization": "Bearer "},
                        {"Authorization": "Basic xyz"}):
            res = await client.get(url, params=params, headers=headers)
            assert res.status_code == 401 and res.json()["code"] == "AUTH_TOKEN_INVALID", (url, headers)


async def test_expired_token_is_401_expired(client):
    from datetime import timedelta as td
    from app.core.security import create_access_token
    shop = await Shop.create(client, roles=False)
    uid_ = (await db_execute("SELECT id, token_version FROM users WHERE store_id = :s", s=uuid.UUID(shop.store_id)))[0]
    token = create_access_token({"sub": str(uid_[0]), "tv": uid_[1]}, expires_delta=td(seconds=-5))
    for url, params in endpoints():
        res = await client.get(url, params=params, headers={"Authorization": f"Bearer {token}"})
        assert res.status_code == 401 and res.json()["code"] == "AUTH_TOKEN_EXPIRED"


async def test_revoked_token_after_password_change_is_401(client):
    shop = await Shop.create(client, roles=False)
    s = await create_staff(client, shop.admin, "STAFF", "w_rev")
    first = await login(client, s["email"], s["password"])
    old = {"Authorization": f"Bearer {first.json()['access_token']}"}
    ch = await client.post("/api/v1/auth/change-password", headers=old,
                           json={"current_password": s["password"], "new_password": "Final12345"})
    assert ch.status_code == 200
    for url, params in endpoints():
        res = await client.get(url, params=params, headers=old)
        assert res.status_code == 401 and res.json()["code"] == "AUTH_TOKEN_REVOKED", url
        ok = await client.get(url, params=params, headers={"Authorization": f"Bearer {ch.json()['access_token']}"})
        assert ok.status_code in (200, 404)


async def test_must_change_password_is_403(client):
    shop = await Shop.create(client, roles=False)
    s = await create_staff(client, shop.admin, "STAFF", "w_must")
    first = await login(client, s["email"], s["password"])
    headers = {"Authorization": f"Bearer {first.json()['access_token']}"}
    for url, params in endpoints():
        res = await client.get(url, params=params, headers=headers)
        assert res.status_code == 403 and res.json()["code"] == "AUTH_MUST_CHANGE_PASSWORD", url


async def test_locked_account_is_denied(client):
    shop = await Shop.create(client)
    await db_execute("UPDATE users SET status = 'LOCKED' WHERE store_id = :s AND role = 'STAFF'",
                     s=uuid.UUID(shop.store_id))
    for url, params in endpoints():
        res = await client.get(url, params=params, headers=shop.staff)
        assert res.status_code in (401, 403) and res.json()["code"] in ("AUTH_ACCOUNT_LOCKED", "AUTH_TOKEN_REVOKED")


# ------------------------------------------------------------------ AC-M6-49: thuê bao hết hạn vẫn đọc được
@pytest.mark.parametrize("sub_status", ["EXPIRED", "CANCELLED"])
async def test_expired_or_cancelled_subscription_can_still_read(client, monkeypatch, sub_status):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    shop, d = await populated(client, monkeypatch)
    await db_execute("UPDATE store_subscriptions SET status = :st, current_period_end = now() - interval '40 days' "
                     "WHERE store_id = :s", st=sub_status, s=uuid.UUID(shop.store_id))
    # xác nhận thuê bao thật sự đang chặn ghi: tạo danh mục thu chi (M9) bị 403 SUBSCRIPTION_READ_ONLY
    blocked = await client.post("/api/v1/expense-categories", headers=shop.admin,
                                json={"name": "x", "type": "EXPENSE", "is_tax_deductible": True})
    assert blocked.status_code == 403 and blocked.json()["code"] == "SUBSCRIPTION_READ_ONLY"
    for role in (shop.admin, shop.mgr, shop.staff):
        for url, params in endpoints(d["id"]):
            res = await client.get(url, params=params, headers=role)
            assert res.status_code == 200, (sub_status, url, res.text)


# ------------------------------------------------------------------ AC-M6-50, 51: chỉ đọc, lặp lại
async def test_endpoints_are_read_only_no_write_methods_no_row_changes(client, monkeypatch):
    shop, d = await populated(client, monkeypatch)
    tables = ("invoice_details", "invoices", "customers", "audit_logs", "products", "stock_movements")

    async def snapshot():
        out = {}
        for t in tables:
            out[t] = (await db_execute(f"SELECT count(*), md5(string_agg(CAST(t AS text), '|' ORDER BY CAST(t AS text))) "
                                       f"FROM {t} t"))[0]
        return out

    before = await snapshot()
    for headers in (shop.admin, shop.mgr, shop.staff, shop.no_sale, {}):
        for url, params in endpoints(d["id"]) + [(SEARCH, {"q": "a\x00"}), (API, {"status": "x"}), (f"{API}/zzz", {})]:
            await client.get(url, params=params, headers=headers)
    assert await snapshot() == before
    for method in ("post", "put", "patch", "delete"):
        for url, _ in endpoints(d["id"]):
            res = await getattr(client, method)(url, headers=shop.admin)
            assert res.status_code in (404, 405), (method, url, res.status_code)
    assert await snapshot() == before


@pytest.mark.parametrize("device_header", [None, "device-1"])
async def test_repeated_get_same_result_with_or_without_device_id(client, monkeypatch, device_header):
    shop, d = await populated(client, monkeypatch)
    headers = {**shop.admin, **({"X-Device-Id": device_header} if device_header else {})}
    results = []
    for _ in range(3):
        for url, params in endpoints(d["id"]):
            res = await client.get(url, params=params, headers=headers)
            assert res.status_code == 200
            results.append(json.dumps(res.json(), sort_keys=True))
    assert results[0:3] == results[3:6] == results[6:9]


# ------------------------------------------------------------------ AC-M6-45: không lộ dữ liệu nhạy cảm
@pytest.mark.parametrize("role", ["ADMIN", "MANAGER", "STAFF"])
async def test_no_sensitive_keys_and_exact_allow_list(client, monkeypatch, role):
    shop, d = await populated(client, monkeypatch)
    anon = await shop.device("SN-ANON", await shop.product(), code="HD-ANON")  # khách null
    headers = {"ADMIN": shop.admin, "MANAGER": shop.mgr, "STAFF": shop.staff}[role]
    for url, params in [(SEARCH, {"q": "SN-1"}), (SEARCH, {"q": "SN-ANON"}), (SEARCH, {"q": "0912345678"}),
                        (API, {}), (f"{API}/{d['id']}", {}), (f"{API}/{anon['id']}", {})]:
        res = await client.get(url, params=params, headers=headers)
        assert res.status_code == 200
        body = res.json()
        assert sensitive_hits(body) == [], (url, sensitive_hits(body))
        rows = body["items"] if "items" in body else [body]
        assert rows
        for it in rows:
            extra = {"match_type"} if url == SEARCH else set()
            assert set(it) == ITEM_KEYS | extra, (url, set(it) ^ (ITEM_KEYS | extra))
            if it["customer"] is not None:
                assert set(it["customer"]) == CUSTOMER_KEYS
    raw = (await client.get(f"{API}/{d['id']}", headers=headers)).text
    for needle in ("70000", "cost_price", "average_cost", str(shop.staff_id)):  # giá vốn, người lập
        assert needle not in raw


async def test_no_sensitive_data_after_a_real_pos_sale_with_payments_and_cost(client):
    """Bán thật qua POS (có giá vốn, thanh toán nhiều phương thức, điểm tích lũy) rồi quét khóa JSON."""
    from tests.pos.pos_helpers import item, make_product, new_shop, pay, sell
    shop = await new_shop(client)
    cust = await client.post("/api/v1/customers", headers=shop["admin"], json={"name": "KH", "phone": "0912345678"})
    assert cust.status_code in (200, 201)
    phone = await make_product(client, shop["admin"], price=200_000, stock="3", track_warranty=True,
                               warranty_days=365)
    inv = await sell(client, shop["staff"], [item(phone, serial="Real-1")],
                     [pay("CASH", shop["cash"], 100_000), pay("CASH", shop["cash"], 100_000)],
                     customer_id=cust.json()["id"])
    for headers in (shop["admin"], shop["staff"]):
        for url, params in ((SEARCH, {"q": "real-1"}), (API, {}), (SEARCH, {"q": "0912345678"})):
            res = await client.get(url, params=params, headers=headers)
            assert res.status_code == 200 and res.json()["items"], (url, res.text)
            assert sensitive_hits(res.json()) == []
            it = res.json()["items"][0]
            assert it["invoice_code"] == inv["invoice_code"] and it["status"] == "ACTIVE" and it["serial"] == "Real-1"
            assert it["customer"]["phone"] == "0912345678"


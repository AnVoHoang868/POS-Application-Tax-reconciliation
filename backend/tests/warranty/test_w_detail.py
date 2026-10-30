"""M6 GET /warranty/{invoice_detail_id}: chi tiết, 404, khách ẩn danh và đã xóa mềm (UC-M6-03; AC-M6-39..44)."""
import uuid
from datetime import date, timedelta

import pytest

from tests.helpers import db_execute
from tests.warranty.w_helpers import (
    API, CUSTOMER_KEYS, ITEM_KEYS, NOW, TODAY, Shop, at_vn, bulk_devices, end_of, freeze, uid,
)

pytestmark = pytest.mark.asyncio


def ids(res):
    assert res.status_code == 200, res.text
    return [i["invoice_detail_id"] for i in res.json()["items"]]


# ------------------------------------------------------------------ AC-M6-39, 40, 42, 43
async def test_detail_full_fields(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product("Máy giặt"), await shop.customer("Nguyễn Văn A", "0912345678")
    d = await shop.device("SN-DETAIL", p, sold_at=at_vn(date(2026, 10, 28), 14), days=365, customer_id=k["id"])
    res = await shop.get(f"{API}/{d['id']}")
    assert res.status_code == 200
    it = res.json()
    assert set(it) == ITEM_KEYS and "match_type" not in it
    assert set(it["customer"]) == CUSTOMER_KEYS
    assert it["customer"] == {"id": k["id"], "name": "Nguyễn Văn A", "phone": "0912345678", "is_deleted": False}
    assert (it["product_name"], it["sku"], it["serial"], it["invoice_code"]) == ("Máy giặt", p["sku"], "SN-DETAIL", d["code"])
    assert (it["warranty_days"], it["status"], it["days_remaining"]) == (365, "ACTIVE", 363)
    assert it["sold_at"] == "2026-10-28T07:00:00Z" and it["warranty_start_date"] == "2026-10-28T07:00:00Z"
    assert it["warranty_end_date"] == "2027-10-28T16:59:59Z"


async def test_detail_404_is_identical_for_all_reasons_and_400_for_bad_uuid(client, monkeypatch):
    freeze(monkeypatch)
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    pb = await b.product()
    other_store = await b.device("SN-X", pb)
    pending = await a.device("SN-PEND", await a.product(), status="PENDING_PAYMENT")
    bodies = []
    for target in (uid(), other_store["id"], pending["id"], str(uuid.UUID(int=0))):
        res = await a.get(f"{API}/{target}")
        assert res.status_code == 404
        bodies.append((res.json()["code"], res.json()["detail"]))
    assert len(set(bodies)) == 1 and bodies[0][0] == "NOT_FOUND"
    for bad in ("abc", "123", "not-a-uuid", "0" * 40):
        res = await a.get(f"{API}/{bad}")
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
        assert res.json()["details"]["fields"][0]["field"] == "invoice_detail_id"
    assert (await b.get(f"{API}/{other_store['id']}")).status_code == 200


async def test_customer_anonymous_and_soft_deleted(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product(), await shop.customer("Khách xóa", "0912345678")
    anon = await shop.device("ANON", p, sold_at=at_vn(date(2026, 10, 20)))
    dele = await shop.device("DELD", p, sold_at=at_vn(date(2026, 10, 21)), customer_id=k["id"])
    await db_execute("UPDATE customers SET is_deleted = true WHERE id = :i", i=uuid.UUID(k["id"]))
    a = (await shop.get(f"{API}/{anon['id']}")).json()
    assert a["customer"] is None and set(a) == ITEM_KEYS
    d = (await shop.get(f"{API}/{dele['id']}")).json()
    assert d["customer"] == {"id": k["id"], "name": "Khách xóa", "phone": None, "is_deleted": True}  # SEC-M6-02: che SĐT
    listed = {i["invoice_detail_id"]: i["customer"] for i in (await shop.get(API)).json()["items"]}
    assert listed[anon["id"]] is None
    assert listed[dele["id"]] == {"id": k["id"], "name": "Khách xóa", "phone": None, "is_deleted": True}


async def test_customer_without_phone_has_null_phone(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    k = await shop.customer("Không SĐT")
    d = await shop.device("NOPHONE", await shop.product(), customer_id=k["id"])
    assert (await shop.get(f"{API}/{d['id']}")).json()["customer"]["phone"] is None


async def test_combo_child_detail_and_list(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    combo, part = await shop.product("Combo Tết"), await shop.product("Loa")
    inv = await shop.invoice([
        {"product_id": combo["id"], "serial": None, "warranty_days": 0, "line_type": "COMBO_PARENT", "key": "p"},
        {"product_id": part["id"], "serial": "CMB-1", "line_type": "COMBO_CHILD", "parent_key": "p", "key": "c"}])
    one = (await shop.get(f"{API}/{inv['details']['c']}")).json()
    assert (one["line_type"], one["combo_parent_product_name"], one["product_name"]) == ("COMBO_CHILD", "Combo Tết", "Loa")
    assert ids(await shop.get(API)) == [inv["details"]["c"]]
    assert (await shop.get(f"{API}/{inv['details']['p']}")).status_code == 404



"""Cờ giảm VAT 20% (ADR S3): `PATCH products` đặt `vat_reduction_status`, POS chụp `vat_reduction_eligible` lúc bán,
collector tách bucket theo cờ; kiểm snapshot thuế suất lệch bảng luật."""
import uuid
from decimal import Decimal

import pytest

from app.modules.tax.collector import collect_revenue_buckets, count_snapshot_mismatches
from tests.helpers import db_execute
from tests.pos.pos_helpers import item, make_combo, pay, sell
from tests.tax.source_helpers import (
    Y, add_einvoice, make_product, revenue_of, rules_in, sell_at, shop_with_cash, vn,
)

PRODUCTS = "/api/v1/products"


async def _flags(invoice_id: str) -> dict[str, bool]:
    rows = await db_execute("SELECT line_type, product_id, vat_reduction_eligible FROM invoice_details "
                            "WHERE invoice_id = :i ORDER BY line_no", i=invoice_id)
    return {f"{r[0]}:{r[1]}": r[2] for r in rows}


async def _set_status(client, shop, product, status: str):
    return await client.patch(f"{PRODUCTS}/{product['id']}", headers=shop["admin"],
                              json={"vat_reduction_status": status})


@pytest.mark.asyncio
async def test_patch_product_sets_vat_reduction_status(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="3")
    assert product["vat_reduction_status"] == "UNREVIEWED"          # mặc định

    ok = await _set_status(client, shop, product, "ELIGIBLE")
    bad = await _set_status(client, shop, product, "MAYBE")
    staff = await client.patch(f"{PRODUCTS}/{product['id']}", headers=shop["staff"],
                               json={"vat_reduction_status": "EXCLUDED"})

    assert ok.status_code == 200 and ok.json()["vat_reduction_status"] == "ELIGIBLE"
    assert bad.status_code == 400
    assert staff.status_code == 403
    assert (await client.get(f"{PRODUCTS}/{product['id']}", headers=shop["staff"])).json()[
        "vat_reduction_status"] == "ELIGIBLE"
    assert (await _set_status(client, shop, product, "EXCLUDED")).json()["vat_reduction_status"] == "EXCLUDED"
    audits = await db_execute("SELECT count(*) FROM audit_logs WHERE target_id = :i AND changes_summary LIKE "
                              "'%vat_reduction_status%'", i=product["id"])
    assert audits[0][0] == 2


@pytest.mark.asyncio
async def test_checkout_snapshots_flag_per_line_and_later_changes_do_not_rewrite(client):
    shop = await shop_with_cash(client)
    eligible = await make_product(client, shop["admin"], price=100_000, stock="9")
    excluded = await make_product(client, shop["admin"], price=50_000, stock="9")
    plain = await make_product(client, shop["admin"], price=30_000, stock="9")
    await _set_status(client, shop, eligible, "ELIGIBLE")
    await _set_status(client, shop, excluded, "EXCLUDED")
    invoice = await sell(client, shop["staff"], [item(eligible), item(excluded), item(plain)],
                         [pay("CASH", shop["cash"], 180_000)])

    flags = await _flags(invoice["id"])

    assert flags == {f"NORMAL:{eligible['id']}": True, f"NORMAL:{excluded['id']}": False,
                     f"NORMAL:{plain['id']}": False}
    await _set_status(client, shop, eligible, "EXCLUDED")        # đổi sau khi bán: bản chụp giữ nguyên
    assert (await _flags(invoice["id"]))[f"NORMAL:{eligible['id']}"] is True


@pytest.mark.asyncio
async def test_combo_children_follow_their_own_product_and_parent_stays_false(client):
    shop = await shop_with_cash(client)
    a = await make_product(client, shop["admin"], price=200_000, stock="5")
    b = await make_product(client, shop["admin"], price=100_000, stock="5")
    combo = await make_combo(client, shop["admin"], 300_000, [(a, "1"), (b, "1")])
    await _set_status(client, shop, a, "ELIGIBLE")
    await _set_status(client, shop, combo, "ELIGIBLE")   # cờ của combo cha không dùng: doanh thu nằm ở dòng con
    invoice = await sell_at(client, shop, combo, vn(10, 10))

    flags = await _flags(invoice["id"])

    assert flags[f"COMBO_PARENT:{combo['id']}"] is False
    assert flags[f"COMBO_CHILD:{a['id']}"] is True and flags[f"COMBO_CHILD:{b['id']}"] is False


@pytest.mark.asyncio
async def test_collector_splits_buckets_by_vat_reduction_flag(client, db_session):
    shop = await shop_with_cash(client)
    eligible = await make_product(client, shop["admin"], price=100_000, stock="9")
    plain = await make_product(client, shop["admin"], price=40_000, stock="9")
    await _set_status(client, shop, eligible, "ELIGIBLE")
    reduced_invoice = await sell_at(client, shop, eligible, vn(11, 11), quantity="2")
    await add_einvoice(shop, reduced_invoice)          # chỉ khi hóa đơn điện tử ISSUED có ghi chú thì mới thành bucket giảm
    await sell_at(client, shop, plain, vn(11, 12))
    await sell_at(client, shop, plain, vn(2, 12))

    buckets = await collect_revenue_buckets(db_session, uuid.UUID(shop["store_id"]), Y, 4)

    assert revenue_of(buckets, quarter=4, reduced=True) == Decimal(200_000)
    assert revenue_of(buckets, quarter=4, reduced=False) == Decimal(40_000)
    assert revenue_of(buckets, quarter=1, reduced=False) == Decimal(40_000)
    assert revenue_of(buckets, quarter=1, reduced=True) == Decimal(0)


@pytest.mark.asyncio
async def test_snapshot_mismatch_is_counted_against_rule_set(client, db_session):
    shop = await shop_with_cash(client)
    store = uuid.UUID(shop["store_id"])
    product = await make_product(client, shop["admin"], price=100_000, stock="9")
    await sell_at(client, shop, product, vn(3, 3))
    drifted = await sell_at(client, shop, product, vn(3, 4))
    rules = await rules_in(db_session)
    assert await count_snapshot_mismatches(db_session, store, Y, 4, rules) == 0

    await db_execute("UPDATE invoice_details SET vat_rate_snapshot = 0.0200 WHERE invoice_id = :i", i=drifted["id"])

    assert await count_snapshot_mismatches(db_session, store, Y, 4, rules) == 1
    assert await count_snapshot_mismatches(db_session, store, Y, 1, rules) == 1
    # Cửa hàng thứ hai có dữ liệu lệch riêng: mỗi cửa hàng chỉ đếm dòng của mình
    other = await shop_with_cash(client)
    other_product = await make_product(client, other["admin"], price=100_000, stock="9")
    other_invoice = await sell_at(client, other, other_product, vn(3, 3), quantity="2")
    await db_execute("UPDATE invoice_details SET pit_rate_snapshot = 0.0100 WHERE invoice_id = :i", i=other_invoice["id"])
    assert await count_snapshot_mismatches(db_session, store, Y, 4, rules) == 1
    assert await count_snapshot_mismatches(db_session, uuid.UUID(other["store_id"]), Y, 4, rules) == 1

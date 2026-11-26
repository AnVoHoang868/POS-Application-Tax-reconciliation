"""QA độc lập lát S3 M11: collector, chứng từ chi phí, cờ giảm VAT 20%.

Kỳ vọng suy từ spec m11-spec.md (3.3, 3.6.2, 3.8, 10.2, mục 16) và ADR mục 6, lập TRƯỚC khi đọc mã/test sẵn có.
Dữ liệu dựng bằng API thật; chỉ UPDATE thời điểm (completed_at / return_time / expense_time) như helper chung.
"""
import hashlib
import uuid
from datetime import datetime, timezone
from decimal import Decimal

import pytest

from app.modules.tax.collector import collect_cogs, collect_expense_groups, collect_revenue_buckets, collect_settlement
from app.modules.tax.collector.types import SettlementManual
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import InputsIn, ProfileIn
from tests.expenses.m9_helpers import EXP, Shop, ledger_rows
from tests.helpers import db_execute, ready_staff
from tests.m3_helpers import create_account
from tests.pos.pos_helpers import API, item, make_combo, pay
from tests.returns.return_helpers import RET, add_manager, make_voucher, set_settings
from tests.tax.source_helpers import (
    Y, add_einvoice, make_category, make_product, return_at, revenue_of, rules_in, sell, sell_at, shop_with_cash,
    spend, vn,
    void_expense,
)

UTC = timezone.utc
NONCASH_MIN = Decimal(5_000_000)
D = Decimal


def _utc(month, day, hour=0, minute=0, second=0, year=Y):
    return datetime(year, month, day, hour, minute, second, tzinfo=UTC)


async def _rev(db, shop, q=4, year=Y):
    return await collect_revenue_buckets(db, uuid.UUID(shop["store_id"]), year, q)


def _by_quarter(buckets):
    out = {}
    for b in buckets:
        out[b.quarter] = out.get(b.quarter, D(0)) + b.revenue
    return out


# ============================================================ (a) biên múi giờ
@pytest.mark.asyncio
async def test_m11_s3_tz_q1_q2_boundary_vn(client, db_session):
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="30")
    await sell_at(client, shop, p, vn(3, 31, 23, 59, 59), quantity="1")
    await sell_at(client, shop, p, vn(4, 1, 0, 0, 0), quantity="2")
    assert _by_quarter(await _rev(db_session, shop)) == {1: D(100_000), 2: D(200_000)}
    # through_quarter=1 chỉ lấy hóa đơn lúc 23:59:59 ngày 31/3
    assert _by_quarter(await _rev(db_session, shop, 1)) == {1: D(100_000)}


@pytest.mark.asyncio
async def test_m11_s3_tz_q4_and_year_end_vn(client, db_session):
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="30")
    await sell_at(client, shop, p, vn(12, 31, 23, 59, 59), quantity="1")
    await sell_at(client, shop, p, vn(1, 1, 0, 0, 0, year=Y + 1), quantity="2")
    await sell_at(client, shop, p, vn(1, 1, 0, 0, 0), quantity="3")                 # đầu năm Q1
    await sell_at(client, shop, p, vn(12, 31, 23, 59, 59, year=Y - 1), quantity="4")  # cuối năm trước
    assert _by_quarter(await _rev(db_session, shop)) == {1: D(300_000), 4: D(100_000)}
    # năm sau thấy hóa đơn 00:00:00 01/01 (và chỉ nó)
    assert _by_quarter(await _rev(db_session, shop, 4, Y + 1)) == {1: D(200_000)}


@pytest.mark.asyncio
async def test_m11_s3_tz_same_instant_different_utc_date(client, db_session):
    """Cùng khoảnh khắc nhưng ngày UTC khác ngày VN."""
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="40")
    # 16:59:59 UTC 31/3 = 23:59:59 VN 31/3 -> Q1 ; 17:00:00 UTC 31/3 = 00:00:00 VN 01/4 -> Q2
    await sell_at(client, shop, p, _utc(3, 31, 16, 59, 59), quantity="1")
    await sell_at(client, shop, p, _utc(3, 31, 17, 0, 0), quantity="2")
    # 17:00:00 UTC 31/12/Y-1 = 00:00:00 VN 01/01/Y -> Q1 năm Y (ngày UTC thuộc năm trước)
    await sell_at(client, shop, p, _utc(12, 31, 17, 0, 0, year=Y - 1), quantity="3")
    # 16:59:59 UTC 31/12/Y-1 = 23:59:59 VN 31/12/Y-1 -> ngoài năm Y
    await sell_at(client, shop, p, _utc(12, 31, 16, 59, 59, year=Y - 1), quantity="4")
    # 16:59:59 UTC 31/12/Y = 23:59:59 VN -> Q4 ; 17:00:00 UTC 31/12/Y = 00:00 VN 01/01/Y+1 -> ngoài
    await sell_at(client, shop, p, _utc(12, 31, 16, 59, 59), quantity="5")
    await sell_at(client, shop, p, _utc(12, 31, 17, 0, 0), quantity="6")
    # 01/4 06:00 VN = 31/3 23:00 UTC -> vẫn Q2 dù ngày UTC là 31/3
    await sell_at(client, shop, p, vn(4, 1, 6), quantity="7")
    assert _by_quarter(await _rev(db_session, shop)) == {
        1: D(100_000 + 300_000), 2: D(200_000 + 700_000), 4: D(500_000)}


@pytest.mark.asyncio
async def test_m11_s3_tz_return_boundaries(client, db_session):
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="30")
    inv = await sell_at(client, shop, p, vn(2, 2), quantity="4")
    await return_at(client, shop, inv, vn(3, 31, 23, 59, 59), quantity="1")   # Q1
    await return_at(client, shop, inv, vn(4, 1, 0, 0, 0), quantity="1")       # Q2
    await return_at(client, shop, inv, _utc(12, 31, 17, 0, 0), quantity="1")  # 00:00 VN năm sau: ngoài năm
    assert _by_quarter(await _rev(db_session, shop)) == {1: D(400_000 - 100_000), 2: D(-100_000)}


# ============================================================ (b) trạng thái hóa đơn
@pytest.mark.asyncio
async def test_m11_s3_only_completed_invoices(client, db_session):
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="30")
    await sell_at(client, shop, p, vn(5, 5), quantity="1")
    pending = await sell(client, shop["staff"], [item(p)], [pay("VIETQR", shop["bank"], 100_000)])
    cancelled = await sell(client, shop["staff"], [item(p, "2")], [pay("VIETQR", shop["bank"], 200_000)])
    r = await client.post(f"{API}/invoices/{cancelled['id']}/cancel-pending", headers=shop["staff"],
                          json={"reason": "Khách hủy"})
    assert r.status_code == 200
    states = {x[0]: x[1] for x in await db_execute(
        "SELECT id::text, status FROM invoices WHERE store_id = :s", s=shop["store_id"])}
    assert states[pending["id"]] == "PENDING_PAYMENT" and states[cancelled["id"]] == "CANCELLED"
    # đặt completed_at vào kỳ cho cả hai để chỉ còn trạng thái quyết định
    for inv in (pending, cancelled):
        await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(5, 6), i=inv["id"])
    assert revenue_of(await _rev(db_session, shop)) == D(100_000)
    assert await collect_cogs(db_session, uuid.UUID(shop["store_id"]), Y) == D(
        (await db_execute("SELECT COALESCE(SUM(cost_price*quantity),0) FROM invoice_details d JOIN invoices i ON "
                          "i.id=d.invoice_id WHERE i.store_id=:s AND i.status='COMPLETED'", s=shop["store_id"]))[0][0])


# ============================================================ (c) combo và giảm giá
@pytest.mark.asyncio
async def test_m11_s3_combo_revenue_equals_paid_not_parent(client, db_session):
    shop = await shop_with_cash(client)
    a = await make_product(client, shop["admin"], price=200_000, stock="5")
    b = await make_product(client, shop["admin"], price=100_000, stock="5")
    combo = await make_combo(client, shop["admin"], 240_000, [(a, "1"), (b, "1")])   # giá combo rẻ hơn tổng thành phần
    inv = await sell_at(client, shop, combo, vn(6, 6), quantity="2")
    assert inv["payment_amount"] == 480_000
    assert revenue_of(await _rev(db_session, shop)) == D(480_000)   # không cộng thêm COMBO_PARENT


@pytest.mark.asyncio
async def test_m11_s3_discounts_allocated_to_lines_by_industry(client, db_session):
    shop = await shop_with_cash(client)
    goods = await make_product(client, shop["admin"], price=200_000, stock="5")
    svc = await make_product(client, shop["admin"], price=100_000, stock="5", tax_category_code="SERVICES_CONSTRUCTION")
    await make_voucher(client, shop["admin"], "QA10", 10)
    inv = await sell(client, shop["admin"], [item(goods), item(svc)], [pay("CASH", shop["cash"], 255_000)],
                     voucher_code="QA10", manual_discount={"amount": 15_000, "reason": "Khách quen"})
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(7, 7), i=inv["id"])
    assert inv["payment_amount"] == 255_000 and inv["discount_amount"] == 45_000
    buckets = await _rev(db_session, shop)
    # Tổng bằng tiền khách trả; phân bổ tỷ lệ theo giá trị dòng: 2/3 và 1/3 của 45.000 giảm
    assert revenue_of(buckets) == D(255_000)
    assert revenue_of(buckets, industry="DISTRIBUTION") == D(170_000)
    assert revenue_of(buckets, industry="SERVICE_NO_MATERIAL") == D(85_000)
    # khớp từng dòng hóa đơn trả về
    line_amounts = {l["product_id"]: l["amount"] for l in inv["lines"]}
    assert line_amounts[goods["id"]] == 170_000 and line_amounts[svc["id"]] == 85_000


# ============================================================ (d) hàng trả
@pytest.mark.asyncio
async def test_m11_s3_return_in_later_quarter_and_partial(client, db_session):
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="30")
    inv = await sell_at(client, shop, p, vn(3, 20), quantity="4")
    await return_at(client, shop, inv, vn(4, 2), quantity="1")      # trả một phần, kỳ sau
    await return_at(client, shop, inv, vn(8, 8), quantity="2")      # trả tiếp, quý 3
    q = _by_quarter(await _rev(db_session, shop))
    assert q == {1: D(400_000), 2: D(-100_000), 3: D(-200_000)}
    assert _by_quarter(await _rev(db_session, shop, 1)) == {1: D(400_000)}


@pytest.mark.asyncio
async def test_m11_s3_pending_return_not_counted_until_approved(client, db_session):
    shop = await add_manager(client, await shop_with_cash(client))
    await set_settings(client, shop, refund_approval_threshold=100_000)
    p = await make_product(client, shop["admin"], price=300_000, stock="5", purchase_price=120_000)
    inv = await sell_at(client, shop, p, vn(2, 2))
    ret = await return_at(client, shop, inv, vn(2, 3))
    assert ret["status"] == "PENDING_APPROVAL"
    store = uuid.UUID(shop["store_id"])
    assert revenue_of(await _rev(db_session, shop)) == D(300_000)
    assert await collect_cogs(db_session, store, Y) == D(120_000)        # giá vốn hàng trả chưa trừ
    ok = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["manager"])
    assert ok.status_code == 200 and ok.json()["status"] == "COMPLETED"
    (rt,) = (await db_execute("SELECT return_time FROM return_orders WHERE id = :i", i=ret["id"]))[0]
    assert rt > vn(2, 3)       # duyệt đặt lại return_time (không còn là mốc lập phiếu 3/2)
    await db_execute("UPDATE return_orders SET return_time = :t WHERE id = :i", t=vn(10, 10), i=ret["id"])
    q = _by_quarter(await _rev(db_session, shop))
    assert q == {1: D(300_000), 4: D(-300_000)}
    assert await collect_cogs(db_session, store, Y) == D(0)            # giá vốn trả trừ khỏi [10a]


@pytest.mark.asyncio
async def test_m11_s3_cogs_net_of_returned_cost_and_partial(client, db_session):
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="20", purchase_price=60_000)
    inv = await sell_at(client, shop, p, vn(1, 15), quantity="5")
    store = uuid.UUID(shop["store_id"])
    assert await collect_cogs(db_session, store, Y) == D(5 * 60_000)
    await return_at(client, shop, inv, vn(9, 9), quantity="2")
    assert await collect_cogs(db_session, store, Y) == D(3 * 60_000)
    # trả không nhập lại kho vẫn trừ giá vốn (spec 6)
    await return_at(client, shop, inv, vn(9, 10), quantity="1", restock=False)
    assert await collect_cogs(db_session, store, Y) == D(2 * 60_000)
    # trả hàng năm sau không đụng giá vốn năm Y
    await return_at(client, shop, inv, vn(1, 2, year=Y + 1), quantity="1")
    assert await collect_cogs(db_session, store, Y) == D(2 * 60_000)


@pytest.mark.asyncio
async def test_m11_s3_return_with_voucher_refunds_discounted_amount(client, db_session):
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="10")
    await make_voucher(client, shop["admin"], "QA10R", 10)
    inv = await sell(client, shop["staff"], [item(p, "2")], [pay("CASH", shop["cash"], 180_000)], voucher_code="QA10R")
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(2, 2), i=inv["id"])
    await return_at(client, shop, inv, vn(5, 5), quantity="2")   # có voucher: M8 chỉ cho trả hết một lần
    assert _by_quarter(await _rev(db_session, shop)) == {1: D(180_000), 2: D(-180_000)}


# ============================================================ (e) cách ly cửa hàng
@pytest.mark.asyncio
async def test_m11_s3_store_isolation_all_collectors(client, db_session):
    a, b = await shop_with_cash(client), await shop_with_cash(client)
    pa = await make_product(client, a["admin"], price=100_000, stock="20", purchase_price=40_000)
    pb = await make_product(client, b["admin"], price=700_000, stock="20", purchase_price=500_000)
    await sell_at(client, a, pa, vn(2, 2), quantity="3")
    inv_b = await sell_at(client, b, pb, vn(2, 2), quantity="2")
    await return_at(client, b, inv_b, vn(3, 3), quantity="1")
    cat_a, cat_b = await make_category(client, a), await make_category(client, b)
    await spend(client, a, cat_a, 1_000_000, when=vn(4, 4), group="D")
    await spend(client, b, cat_b, 2_000_000, when=vn(4, 4), group="E")
    sa, sb = uuid.UUID(a["store_id"]), uuid.UUID(b["store_id"])

    assert revenue_of(await _rev(db_session, a)) == D(300_000)
    assert revenue_of(await _rev(db_session, b)) == D(1_400_000 - 700_000)
    assert await collect_cogs(db_session, sa, Y) == D(3 * 40_000)
    assert await collect_cogs(db_session, sb, Y) == D(2 * 500_000 - 500_000)
    ga = await collect_expense_groups(db_session, sa, Y, NONCASH_MIN)
    gb = await collect_expense_groups(db_session, sb, Y, NONCASH_MIN)
    assert (ga.groups["D"], ga.groups["E"]) == (D(1_000_000), D(0))
    assert (gb.groups["D"], gb.groups["E"]) == (D(0), D(2_000_000))
    # cửa hàng không tồn tại: rỗng
    ghost = uuid.uuid4()
    assert await _empty(db_session, ghost)


async def _empty(db, store):
    return (await collect_revenue_buckets(db, store, Y, 4) == ()
            and await collect_cogs(db, store, Y) == D(0)
            and not (await collect_expense_groups(db, store, Y, NONCASH_MIN)).excluded)


# ============================================================ (f) chi phí
@pytest.mark.asyncio
async def test_m11_s3_expense_eligibility_matrix(client, db_session):
    shop = await shop_with_cash(client)
    bank = await create_account(client, shop["admin"], opening_balance=1_000_000_000, account_type="BANK")
    wallet = await create_account(client, shop["admin"], opening_balance=1_000_000_000, account_type="E_WALLET")
    cat = await make_category(client, shop)
    nodeduct = await make_category(client, shop, deductible=False)
    income = await make_category(client, shop, type_="OTHER_INCOME")
    t = vn(6, 6)
    HD, BK, NO = ("HOA_DON", "HD-1"), ("BANG_KE", "BK-1"), ("NONE", None)
    ex = {}
    ex["no_doc"] = await spend(client, shop, cat, 1_000_000, when=t, document=NO, group="D")
    ex["hd"] = await spend(client, shop, cat, 1_100_000, when=t, document=HD, group="D")
    ex["bk"] = await spend(client, shop, cat, 1_200_000, when=t, document=BK, group="E")
    ex["cash_4999999"] = await spend(client, shop, cat, 4_999_999, when=t, document=HD, group="D")
    ex["cash_5000000"] = await spend(client, shop, cat, 5_000_000, when=t, document=HD, group="D")
    ex["cash_5000001"] = await spend(client, shop, cat, 5_000_001, when=t, document=HD, group="D")
    ex["bank_5000000"] = await spend(client, shop, cat, 5_000_000, account=bank, when=t, document=HD, group="D")
    ex["wallet_9000000"] = await spend(client, shop, cat, 9_000_000, account=wallet, when=t, document=BK, group="B")
    ex["voided"] = await spend(client, shop, cat, 1_300_000, when=t, document=HD, group="D")
    await void_expense(client, shop, ex["voided"])
    ex["nodeduct"] = await spend(client, shop, nodeduct, 1_400_000, when=t, document=HD, group="D")
    ex["income"] = await spend(client, shop, income, 1_500_000, when=t, document=NO, group="NONE")
    ex["no_group"] = await spend(client, shop, cat, 1_600_000, when=t, document=HD, group="NONE")
    ex["prev_year"] = await spend(client, shop, cat, 1_700_000, when=vn(12, 31, 23, 59, 59, year=Y - 1))
    ex["next_year"] = await spend(client, shop, cat, 1_800_000, when=vn(1, 1, 0, 0, 0, year=Y + 1))
    ex["jan1"] = await spend(client, shop, cat, 100_000, when=vn(1, 1, 0, 0, 0), document=HD, group="D")
    ex["dec31"] = await spend(client, shop, cat, 200_000, when=vn(12, 31, 23, 59, 59), document=HD, group="D")

    res = await collect_expense_groups(db_session, uuid.UUID(shop["store_id"]), Y, NONCASH_MIN)
    assert set(res.groups) == {"A", "B", "C", "D", "DD", "E"}
    assert res.groups["D"] == D(1_100_000 + 4_999_999 + 5_000_000 + 100_000 + 200_000)
    assert res.groups["E"] == D(1_200_000)
    assert res.groups["B"] == D(9_000_000)
    assert res.groups["A"] == res.groups["C"] == res.groups["DD"] == D(0)
    reasons = {x.expense_id: x.reason.value for x in res.excluded}
    want = {"no_doc": "NO_DOCUMENT", "cash_5000000": "CASH_OVER_LIMIT", "cash_5000001": "CASH_OVER_LIMIT",
            "voided": "VOIDED", "nodeduct": "NOT_DEDUCTIBLE_CATEGORY", "no_group": "NO_GROUP"}
    # cash_5000000 / 5000001 là CASH_OVER_LIMIT nên bị loại; bank_5000000 được; 4.999.999 được
    # NOTE: `ex["cash_5000000"]` ở dưới tương ứng "đúng 5.000.000 tiền mặt"
    got = {k: reasons.get(uuid.UUID(ex[k]["id"])) for k in ex}
    for k in ("no_doc", "cash_5000000", "cash_5000001", "voided", "nodeduct", "no_group"):
        assert got[k] == want[k], (k, got[k])
    for k in ("hd", "bk", "cash_4999999", "bank_5000000", "wallet_9000000", "jan1", "dec31"):
        assert got[k] is None, k
    # OTHER_INCOME và ngoài năm không xuất hiện ở đâu cả
    for k in ("income", "prev_year", "next_year"):
        assert uuid.UUID(ex[k]["id"]) not in reasons


@pytest.mark.asyncio
async def test_m11_s3_each_group_goes_to_own_key(client, db_session):
    shop = await shop_with_cash(client)
    cat = await make_category(client, shop)
    amounts = {"A": 110_000, "B": 220_000, "C": 330_000, "D": 440_000, "DD": 550_000, "E": 660_000}
    for g, amt in amounts.items():
        await spend(client, shop, cat, amt, when=vn(8, 8), document=("HOA_DON", f"HD-{g}"), group=g)
    res = await collect_expense_groups(db_session, uuid.UUID(shop["store_id"]), Y, NONCASH_MIN)
    assert {k: int(v) for k, v in res.groups.items()} == amounts and not res.excluded


# ============================================================ (g) PUT chứng từ
DOC = "/api/v1/tax/expenses/{}/document"
HOA_DON = {"document_type": "HOA_DON", "document_ref": "HD-77", "pit_expense_group": "D"}


async def _row(eid):
    return (await db_execute("SELECT document_type, document_ref, pit_expense_group, request_hash, amount, status "
                             "FROM expenses WHERE id = :i", i=eid))[0]


@pytest.mark.asyncio
async def test_m11_s3_put_document_permissions(client):
    shop, other = await Shop.create(client, roles=True), await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    _, body = await shop.expense(cat, acc, 100_000)
    url = DOC.format(body["id"])
    manage = (await ready_staff(client, shop.admin, "STAFF", "qa_tm",
                                permissions={"grant": ["tax.manage"], "revoke": []}))["headers"]
    mgr_manage = (await ready_staff(client, shop.admin, "MANAGER", "qa_mm",
                                    permissions={"grant": ["tax.manage"], "revoke": []}))["headers"]
    for h in (shop.mgr, shop.staff):
        r = await client.put(url, headers=h, json=HOA_DON)
        assert r.status_code == 403 and r.json()["code"] == "PERMISSION_DENIED"
    assert (await _row(body["id"]))[0] == "NONE"
    assert (await client.put(url, headers=manage, json=HOA_DON)).status_code == 200
    assert (await client.put(url, headers=mgr_manage, json={**HOA_DON, "pit_expense_group": "E"})).status_code == 200
    assert (await client.put(url, headers=shop.admin, json={**HOA_DON, "pit_expense_group": "B"})).status_code == 200
    assert (await client.put(url, json=HOA_DON)).status_code == 401
    assert (await client.put(url, headers={"Authorization": "Bearer rac"}, json=HOA_DON)).status_code == 401
    r = await client.put(url, headers=other.admin, json=HOA_DON)
    assert r.status_code == 404 and r.json()["code"] == "NOT_FOUND"
    r = await client.put(DOC.format(uuid.uuid4()), headers=shop.admin, json=HOA_DON)
    assert r.status_code == 404
    assert (await _row(body["id"]))[2] == "B"


@pytest.mark.asyncio
async def test_m11_s3_put_document_voided_and_expired(client, monkeypatch):
    from app.core.config import settings
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    _, voided = await shop.expense(cat, acc, 10_000)
    _, live = await shop.expense(cat, acc, 20_000)
    await client.post(f"{EXP}/{voided['id']}/void", headers=shop.admin, json={"reason": "Nhập nhầm"})
    r = await client.put(DOC.format(voided["id"]), headers=shop.admin, json=HOA_DON)
    assert r.status_code == 409
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop.store_id)
    r = await client.put(DOC.format(live["id"]), headers=shop.admin, json=HOA_DON)
    assert r.status_code == 403 and r.json()["code"] == "SUBSCRIPTION_READ_ONLY"
    assert (await _row(live["id"]))[0] == "NONE"


@pytest.mark.asyncio
async def test_m11_s3_put_document_invalid_values(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    _, body = await shop.expense(cat, acc, 10_000)
    url = DOC.format(body["id"])
    bad = [
        {"document_type": "HOA_DON", "pit_expense_group": "D"},                                # thiếu số
        {"document_type": "HOA_DON", "document_ref": "", "pit_expense_group": "D"},            # số rỗng
        {"document_type": "NONE", "document_ref": "X", "pit_expense_group": "NONE"},           # NONE có số
        {"document_type": "HOA_DON", "document_ref": "HD-1", "pit_expense_group": "Z"},        # nhóm lạ
        {"document_type": "HOA_DON", "document_ref": "HD-1", "pit_expense_group": "d"},        # chữ thường
        {"document_type": "HOA_DON", "document_ref": "HD-1", "pit_expense_group": ""},
        {"document_type": "PHIEU", "document_ref": "HD-1", "pit_expense_group": "D"},          # loại lạ
        {"document_type": "HOA_DON", "document_ref": "H" * 101, "pit_expense_group": "D"},     # quá 100 ký tự
        {"document_ref": "HD-1", "pit_expense_group": "D"},                                    # thiếu loại
    ]
    for payload in bad:
        r = await client.put(url, headers=shop.admin, json=payload)
        assert r.status_code == 400, (payload, r.status_code, r.text)
    row = await _row(body["id"])
    assert row[:3] == ("NONE", None, "NONE")
    # biên hợp lệ: số dài đúng 100 ký tự
    ok = await client.put(url, headers=shop.admin, json={**HOA_DON, "document_ref": "H" * 100})
    assert ok.status_code == 200


@pytest.mark.asyncio
async def test_m11_s3_put_document_keeps_money_hash_and_idempotency(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    first, body = await shop.expense(cat, acc, 123_456)
    before, ledger_before = await _row(body["id"]), await ledger_rows(body["id"])
    bal_before = (await db_execute("SELECT current_balance FROM accounts WHERE id=:i", i=acc["id"]))[0][0]
    r = await client.put(DOC.format(body["id"]), headers=shop.admin, json=HOA_DON)
    assert r.status_code == 200
    after = await _row(body["id"])
    assert after[:3] == ("HOA_DON", "HD-77", "D")
    assert after[3:] == before[3:]                       # request_hash, amount, status không đổi
    assert await ledger_rows(body["id"]) == ledger_before
    assert (await db_execute("SELECT current_balance FROM accounts WHERE id=:i", i=acc["id"]))[0][0] == bal_before
    again = await client.post(EXP, headers=shop.admin, json=body)
    assert again.status_code == 200 and again.json()["id"] == first.json()["id"]
    assert len(await ledger_rows(body["id"])) == 1
    # cùng id khác nội dung (số tiền) vẫn là 409
    diff = await client.post(EXP, headers=shop.admin, json={**body, "amount": 123_457})
    assert diff.status_code == 409 and diff.json()["code"] == "DUPLICATE_REQUEST"


# ============================================================ (h) cờ giảm VAT 20%
PRODUCTS = "/api/v1/products"


async def _flags(invoice_id):
    rows = await db_execute("SELECT line_type, product_id::text, vat_reduction_eligible FROM invoice_details "
                            "WHERE invoice_id=:i", i=invoice_id)
    return {(r[0], r[1]): r[2] for r in rows}


@pytest.mark.asyncio
async def test_m11_s3_patch_product_vat_status_and_permissions(client):
    shop = await add_manager(client, await shop_with_cash(client))
    p = await make_product(client, shop["admin"], price=10_000, stock="3")
    assert p["vat_reduction_status"] == "UNREVIEWED"
    for status in ("ELIGIBLE", "EXCLUDED", "UNREVIEWED"):
        r = await client.patch(f"{PRODUCTS}/{p['id']}", headers=shop["admin"], json={"vat_reduction_status": status})
        assert r.status_code == 200 and r.json()["vat_reduction_status"] == status
    for bad in ("MAYBE", "eligible", "", "ELIGIBLE "):
        r = await client.patch(f"{PRODUCTS}/{p['id']}", headers=shop["admin"], json={"vat_reduction_status": bad})
        assert r.status_code == 400, bad
    assert (await client.patch(f"{PRODUCTS}/{p['id']}", headers=shop["staff"],
                               json={"vat_reduction_status": "ELIGIBLE"})).status_code == 403
    assert (await client.patch(f"{PRODUCTS}/{p['id']}", headers=shop["manager"],
                               json={"vat_reduction_status": "ELIGIBLE"})).status_code == 200
    granted = (await ready_staff(client, shop["admin"], "STAFF", "qa_pw",
                                 permissions={"grant": ["product.write"], "revoke": []}))["headers"]
    assert (await client.patch(f"{PRODUCTS}/{p['id']}", headers=granted,
                               json={"vat_reduction_status": "EXCLUDED"})).status_code == 200
    assert (await client.patch(f"{PRODUCTS}/{p['id']}", json={"vat_reduction_status": "EXCLUDED"})).status_code == 401
    other = await shop_with_cash(client)
    assert (await client.patch(f"{PRODUCTS}/{p['id']}", headers=other["admin"],
                               json={"vat_reduction_status": "ELIGIBLE"})).status_code == 404
    assert (await client.get(f"{PRODUCTS}/{p['id']}", headers=shop["admin"])).json()["vat_reduction_status"] == "EXCLUDED"


@pytest.mark.asyncio
async def test_m11_s3_checkout_snapshot_not_rewritten_and_combo_parent_false(client, db_session):
    shop = await shop_with_cash(client)
    el = await make_product(client, shop["admin"], price=100_000, stock="9")
    ex = await make_product(client, shop["admin"], price=50_000, stock="9")
    un = await make_product(client, shop["admin"], price=30_000, stock="9")
    for prod, st in ((el, "ELIGIBLE"), (ex, "EXCLUDED")):
        await client.patch(f"{PRODUCTS}/{prod['id']}", headers=shop["admin"], json={"vat_reduction_status": st})
    inv1 = await sell(client, shop["staff"], [item(el), item(ex), item(un)], [pay("CASH", shop["cash"], 180_000)])
    f1 = await _flags(inv1["id"])
    assert f1 == {("NORMAL", el["id"]): True, ("NORMAL", ex["id"]): False, ("NORMAL", un["id"]): False}
    # đổi trạng thái sau đó
    await client.patch(f"{PRODUCTS}/{el['id']}", headers=shop["admin"], json={"vat_reduction_status": "EXCLUDED"})
    await client.patch(f"{PRODUCTS}/{ex['id']}", headers=shop["admin"], json={"vat_reduction_status": "ELIGIBLE"})
    assert await _flags(inv1["id"]) == f1                     # dòng cũ không đổi
    inv2 = await sell(client, shop["staff"], [item(el), item(ex)], [pay("CASH", shop["cash"], 150_000)])
    assert await _flags(inv2["id"]) == {("NORMAL", el["id"]): False, ("NORMAL", ex["id"]): True}
    # combo: cha luôn false, con theo sản phẩm riêng
    a = await make_product(client, shop["admin"], price=200_000, stock="5")
    b = await make_product(client, shop["admin"], price=100_000, stock="5")
    combo = await make_combo(client, shop["admin"], 300_000, [(a, "1"), (b, "1")])
    for prod in (a, combo):
        await client.patch(f"{PRODUCTS}/{prod['id']}", headers=shop["admin"], json={"vat_reduction_status": "ELIGIBLE"})
    inv3 = await sell(client, shop["staff"], [item(combo)], [pay("CASH", shop["cash"], 300_000)])
    f3 = await _flags(inv3["id"])
    assert f3[("COMBO_PARENT", combo["id"])] is False
    assert f3[("COMBO_CHILD", a["id"])] is True and f3[("COMBO_CHILD", b["id"])] is False
    # collector tách bucket theo cờ (hóa đơn 1 trong Q4)
    await db_execute("UPDATE invoices SET completed_at=:t WHERE id=:i", t=vn(11, 11), i=inv1["id"])
    await add_einvoice(shop, inv1)
    for other in (inv2, inv3):   # đưa hóa đơn còn lại ra ngoài năm để cô lập inv1
        await db_execute("UPDATE invoices SET completed_at=:t WHERE id=:i", t=vn(5, 5, year=Y - 1), i=other["id"])
    buckets = await _rev(db_session, shop)
    assert revenue_of(buckets, reduced=True) == D(100_000) and revenue_of(buckets, reduced=False) == D(80_000)


# ============================================================ (i) tích hợp ca B
@pytest.mark.asyncio
async def test_m11_s3_integration_golden_case_b_from_invoices(client, db_session):
    shop = await shop_with_cash(client)
    p = await make_product(client, shop["admin"], price=100_000_000, stock="40")
    # 4, 5, 6, 5 đơn vị 100tr -> doanh thu quý 400, 500, 600, 500 triệu; mỗi quý chia nhiều hóa đơn
    plan = ((1, 2, 1), (1, 3, 3), (2, 5, 5), (3, 8, 3), (3, 9, 3), (4, 11, 2), (4, 12, 3))
    for _, month, units in plan:
        await sell_at(client, shop, p, vn(month, 10), quantity=str(units))
    store, rules = uuid.UUID(shop["store_id"]), await rules_in(db_session)
    profile = ProfileIn(tax_year=Y, pit_method="REVENUE_PERCENT", provisional_mode="INDUSTRY_RATE_ON_REVENUE",
                        vat_reduction_enabled=False, pit_reduction_enabled=True)
    buckets = await collect_revenue_buckets(db_session, store, Y, 4)
    res = compute(profile, rules, InputsIn(through_quarter=4, revenue=buckets, settlement=None))
    cum = [q.revenue_cum for q in res.quarters]
    assert cum == [400_000_000, 900_000_000, 1_500_000_000, 2_000_000_000]
    exp = {  # q: (vat_cum, vat_period, pit_cum, pit_period, pit_after_cum, pit_after_period)
        1: (0, 0, 0, 0, 0, 0), 2: (0, 0, 0, 0, 0, 0),
        3: (15_000_000, 15_000_000, 2_500_000, 2_500_000, 1_750_000, 1_750_000),
        4: (20_000_000, 5_000_000, 5_000_000, 2_500_000, 3_500_000, 1_750_000)}
    for q in res.quarters:
        assert (q.vat_cum, q.vat_period, q.pit_cum, q.pit_period, q.pit_after_reduction_cum,
                q.pit_after_reduction_period) == exp[q.quarter], q.quarter
    assert not res.blocked
    # tính đến quý 2 chỉ có Q1, Q2 và cùng số liệu
    r2 = compute(profile, rules, InputsIn(through_quarter=2, revenue=await collect_revenue_buckets(
        db_session, store, Y, 2), settlement=None))
    assert [q.revenue_cum for q in r2.quarters] == [400_000_000, 900_000_000]


# ============================================================ (j) idempotency, chỉ đọc
async def _digest(store_id):
    parts = []
    for sql in (
        "SELECT t::text FROM invoices t WHERE store_id=:s",
        "SELECT t::text FROM invoice_details t JOIN invoices i ON i.id=t.invoice_id WHERE i.store_id=:s",
        "SELECT t::text FROM return_orders t WHERE store_id=:s",
        "SELECT t::text FROM expenses t WHERE store_id=:s",
        "SELECT t::text FROM accounts t WHERE store_id=:s",
    ):
        rows = sorted(r[0] for r in await db_execute(sql, s=store_id))
        parts.append(hashlib.sha256("|".join(rows).encode()).hexdigest())
    return parts


@pytest.mark.asyncio
async def test_m11_s3_collectors_idempotent_and_read_only(client, db_session):
    shop = await shop_with_cash(client)
    store = uuid.UUID(shop["store_id"])
    p = await make_product(client, shop["admin"], price=100_000, stock="30", purchase_price=30_000)
    inv = await sell_at(client, shop, p, vn(2, 2), quantity="5")
    await return_at(client, shop, inv, vn(6, 6), quantity="1")
    cat = await make_category(client, shop)
    await spend(client, shop, cat, 600_000, when=vn(3, 3))
    await spend(client, shop, cat, 700_000, when=vn(3, 4), document=("NONE", None), group="NONE")
    before = await _digest(shop["store_id"])

    async def run():
        return (await collect_revenue_buckets(db_session, store, Y, 4),
                await collect_cogs(db_session, store, Y),
                await collect_settlement(db_session, store, Y, NONCASH_MIN,
                                         SettlementManual(pit_provisional_paid=D(1))))

    r1, r2 = await run(), await run()
    assert r1 == r2
    assert await _digest(shop["store_id"]) == before

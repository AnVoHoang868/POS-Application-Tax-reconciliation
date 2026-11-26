"""Collector giá vốn [10a] và chi phí được trừ [10b]..[10e] (spec 3.6.2, 10.2.5, mục 16 điểm 13)."""
import uuid
from decimal import Decimal

import pytest

from app.modules.tax.collector import (
    collect_cogs, collect_expense_groups, collect_revenue_buckets, collect_settlement,
)
from app.modules.tax.collector.expenses import ExpenseRow, exclusion_reason
from app.modules.tax.collector.types import ExclusionReason, SettlementManual
from tests.helpers import db_execute
from tests.m3_helpers import create_account
from tests.pos.pos_helpers import API, make_combo
from tests.returns.return_helpers import do_return, rline
from tests.tax.source_helpers import (
    NONCASH_MIN, Y, make_category, make_product, return_at, revenue_of, sell, sell_at, shop_with_cash, spend,
    void_expense, vn, item, pay,
)

LEGACY_NONE = ("NONE", None)


def _row(**override) -> ExpenseRow:
    base = dict(id=uuid.uuid4(), amount=1_000_000, status="ACTIVE", is_tax_deductible=True,
                document_type="HOA_DON", document_ref="HD-1", pit_expense_group="D",
                account_type="CASH")
    return ExpenseRow(**{**base, **override})


def _reasons(collection) -> dict:
    return {e.expense_id: e.reason for e in collection.excluded}


async def _collect(db, shop, year=Y):
    return await collect_expense_groups(db, uuid.UUID(shop["store_id"]), year, NONCASH_MIN)


# ------------------------------------------------------------------ quy tắc thuần
def test_exclusion_reason_order_and_cash_threshold():
    assert exclusion_reason(_row(), NONCASH_MIN) is None
    assert exclusion_reason(_row(amount=4_999_999), NONCASH_MIN) is None
    assert exclusion_reason(_row(amount=5_000_000), NONCASH_MIN) is ExclusionReason.CASH_OVER_LIMIT
    assert exclusion_reason(_row(amount=5_000_000, account_type="BANK"), NONCASH_MIN) is None
    assert exclusion_reason(_row(amount=9_000_000, account_type="E_WALLET"), NONCASH_MIN) is None
    ordered = [
        (dict(status="VOIDED", is_tax_deductible=False, document_type="NONE", pit_expense_group="NONE",
              amount=9_000_000), ExclusionReason.VOIDED),
        (dict(is_tax_deductible=False, document_type="NONE", pit_expense_group="NONE", amount=9_000_000),
         ExclusionReason.NOT_DEDUCTIBLE_CATEGORY),
        (dict(document_type="NONE", pit_expense_group="NONE", amount=9_000_000), ExclusionReason.NO_DOCUMENT),
        (dict(pit_expense_group="NONE", amount=9_000_000), ExclusionReason.NO_GROUP),
    ]
    for override, reason in ordered:
        assert exclusion_reason(_row(**override), NONCASH_MIN) is reason


# ------------------------------------------------------------------ chi phí trên dữ liệu thật
@pytest.mark.asyncio
async def test_only_qualifying_expenses_are_deducted(client, db_session):
    shop = await shop_with_cash(client)
    bank = await create_account(client, shop["admin"], opening_balance=50_000_000, account_type="BANK")
    ok_cat, bad_cat = await make_category(client, shop), await make_category(client, shop, deductible=False)
    when = vn(5, 5)
    await spend(client, shop, ok_cat, 1_000_000, when=when, group="D")
    await spend(client, shop, ok_cat, 300_000, when=when, group="DD", document=("BANG_KE", "BK-1"))
    await spend(client, shop, ok_cat, 2_000_000, when=when, group="B")
    await spend(client, shop, ok_cat, 8_000_000, account=bank, when=when, group="E")
    await spend(client, shop, ok_cat, 4_999_999, when=when, group="A")
    no_doc = await spend(client, shop, ok_cat, 700_000, when=when, document=LEGACY_NONE)
    no_group = await spend(client, shop, ok_cat, 600_000, when=when, group="NONE")
    big_cash = await spend(client, shop, ok_cat, 5_000_000, when=when)
    not_deductible = await spend(client, shop, bad_cat, 400_000, when=when)
    voided = await spend(client, shop, ok_cat, 500_000, when=when)
    await void_expense(client, shop, voided)
    legacy = await client.post("/api/v1/expenses", headers=shop["admin"], json={
        "id": str(uuid.uuid4()), "category_id": ok_cat["id"], "account_id": shop["cash"]["id"], "amount": 90_000})
    assert legacy.status_code == 201 and legacy.json()["document_type"] == "NONE"  # định dạng cũ: mặc định NONE

    out = await _collect(db_session, shop)

    assert dict(out.groups) == {"A": Decimal(4_999_999), "B": Decimal(2_000_000), "C": Decimal(0),
                                "D": Decimal(1_000_000), "DD": Decimal(300_000), "E": Decimal(8_000_000)}
    assert _reasons(out) == {
        uuid.UUID(no_doc["id"]): ExclusionReason.NO_DOCUMENT, uuid.UUID(no_group["id"]): ExclusionReason.NO_GROUP,
        uuid.UUID(big_cash["id"]): ExclusionReason.CASH_OVER_LIMIT,
        uuid.UUID(not_deductible["id"]): ExclusionReason.NOT_DEDUCTIBLE_CATEGORY,
        uuid.UUID(voided["id"]): ExclusionReason.VOIDED,
        uuid.UUID(legacy.json()["id"]): ExclusionReason.NO_DOCUMENT,
    }


@pytest.mark.asyncio
async def test_income_vouchers_and_other_years_are_not_expenses(client, db_session):
    shop = await shop_with_cash(client)
    income_cat = await make_category(client, shop, type_="OTHER_INCOME")
    cat = await make_category(client, shop)
    res = await client.post("/api/v1/expenses", headers=shop["admin"], json={
        "id": str(uuid.uuid4()), "category_id": income_cat["id"], "account_id": shop["cash"]["id"], "amount": 50_000})
    assert res.status_code == 201
    await spend(client, shop, cat, 111_000, when=vn(1, 1, 0, 0, 0, year=Y + 1))      # năm sau
    await spend(client, shop, cat, 222_000, when=vn(12, 31, 23, 59, 59, year=Y - 1))  # năm trước
    await spend(client, shop, cat, 333_000, when=vn(12, 31, 23, 59, 59))

    out = await _collect(db_session, shop)

    assert out.groups["D"] == Decimal(333_000) and out.excluded == ()


# ------------------------------------------------------------------ giá vốn
@pytest.mark.asyncio
async def test_cogs_is_unrounded_decimal_net_of_returned_cost(client, db_session):
    shop = await shop_with_cash(client)
    store = uuid.UUID(shop["store_id"])
    product = await make_product(client, shop["admin"], price=100_000, stock="20", purchase_price=33_333)
    invoice = await sell_at(client, shop, product, vn(2, 2), quantity="1.5")
    assert await collect_cogs(db_session, store, Y) == Decimal("49999.5")   # không làm tròn ở collector

    await return_at(client, shop, invoice, vn(8, 8), quantity="1", restock=False)  # hàng hủy vẫn trừ giá vốn

    assert await collect_cogs(db_session, store, Y) == Decimal("49999.5") - Decimal(33_333)


@pytest.mark.asyncio
async def test_cogs_counts_combo_children_only_completed_and_in_year(client, db_session):
    shop = await shop_with_cash(client)
    store = uuid.UUID(shop["store_id"])
    a = await make_product(client, shop["admin"], price=200_000, stock="9", purchase_price=20_000)
    b = await make_product(client, shop["admin"], price=100_000, stock="9", purchase_price=10_000)
    combo = await make_combo(client, shop["admin"], 300_000, [(a, "1"), (b, "1")])
    await sell_at(client, shop, combo, vn(9, 9), quantity="2")                       # 2 × (20.000 + 10.000)
    await sell_at(client, shop, a, vn(1, 1, 0, 0, 0, year=Y + 1))                    # ngoài năm
    await sell(client, shop["staff"], [item(a)], [pay("VIETQR", shop["bank"], 200_000)])  # chờ thanh toán

    assert await collect_cogs(db_session, store, Y) == Decimal(60_000)


@pytest.mark.asyncio
async def test_settlement_collection_combines_cogs_expenses_and_manual_inputs(client, db_session):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="9", purchase_price=60_000)
    await sell_at(client, shop, product, vn(3, 3), quantity="2")
    cat = await make_category(client, shop)
    await spend(client, shop, cat, 1_500_000, when=vn(3, 4), group="D")
    await spend(client, shop, cat, 800_000, when=vn(3, 5), document=LEGACY_NONE)

    out = await collect_settlement(db_session, uuid.UUID(shop["store_id"]), Y, NONCASH_MIN,
                                   SettlementManual(pit_provisional_paid=Decimal(10_500_000)))

    assert out.settlement.cogs == Decimal(120_000) and out.settlement.expense_groups["D"] == Decimal(1_500_000)
    assert out.settlement.pit_provisional_paid == Decimal(10_500_000) and out.settlement.disaster_reduction == 0
    assert [e.reason for e in out.excluded_expenses] == [ExclusionReason.NO_DOCUMENT]


@pytest.mark.asyncio
async def test_combo_parent_lines_never_count_in_revenue_or_cogs_for_sale_and_return(client, db_session):
    shop = await shop_with_cash(client)
    store = uuid.UUID(shop["store_id"])
    a = await make_product(client, shop["admin"], price=200_000, stock="9", purchase_price=20_000)
    b = await make_product(client, shop["admin"], price=100_000, stock="9", purchase_price=10_000)
    combo = await make_combo(client, shop["admin"], 300_000, [(a, "1"), (b, "1")])
    invoice = await sell_at(client, shop, combo, vn(2, 2))
    parent = next(line for line in invoice["lines"] if line["line_type"] == "COMBO_PARENT")
    # Dòng cha thật có cost_price 0; đặt khác 0 để chứng minh bộ lọc loại nó (chỉ trong test, không phải luồng thật)
    await db_execute("UPDATE invoice_details SET cost_price = 777777 WHERE id = :i", i=parent["id"])
    assert await collect_cogs(db_session, store, Y) == Decimal(30_000)

    ret = await do_return(client, shop["staff"], invoice, [rline(parent["id"], "1")], shop["cash"])
    await db_execute("UPDATE return_orders SET return_time = :t WHERE id = :i", t=vn(8, 8), i=ret["id"])
    await db_execute("UPDATE return_order_details SET unit_cost = 999999 WHERE return_order_id = :i "
                     "AND line_type = 'COMBO_PARENT'", i=ret["id"])

    assert {line["line_type"] for line in ret["lines"]} == {"COMBO_PARENT", "COMBO_CHILD"}
    assert await collect_cogs(db_session, store, Y) == Decimal(0)           # 30.000 bán trừ 30.000 trả
    buckets = await collect_revenue_buckets(db_session, store, Y, 4)
    assert revenue_of(buckets, quarter=1) == Decimal(300_000) and revenue_of(buckets, quarter=3) == Decimal(-300_000)


@pytest.mark.asyncio
async def test_cancelled_invoice_is_excluded_from_cogs(client, db_session):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="9", purchase_price=60_000)
    await sell_at(client, shop, product, vn(2, 2))
    cancelled = await sell(client, shop["staff"], [item(product)], [pay("VIETQR", shop["bank"], 100_000)])
    res = await client.post(f"{API}/invoices/{cancelled['id']}/cancel-pending", headers=shop["staff"],
                            json={"reason": "Khách đổi ý"})
    assert res.status_code == 200 and res.json()["status"] == "CANCELLED"
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(2, 3), i=cancelled["id"])

    assert await collect_cogs(db_session, uuid.UUID(shop["store_id"]), Y) == Decimal(60_000)


@pytest.mark.asyncio
async def test_expense_flag_is_the_vouchers_own_snapshot_not_the_current_category_flag(client, db_session):
    shop = await shop_with_cash(client)
    cat = await make_category(client, shop, deductible=True)
    kept = await spend(client, shop, cat, 1_000, when=vn(5, 5))
    patched = await client.patch(f"/api/v1/expense-categories/{cat['id']}", headers=shop["admin"],
                                 json={"is_tax_deductible": False})
    assert patched.status_code == 200
    later = await spend(client, shop, cat, 2_000, when=vn(5, 6))

    out = await _collect(db_session, shop)

    assert out.groups["D"] == Decimal(1_000)                                 # phiếu lập khi còn trừ được
    assert _reasons(out) == {uuid.UUID(later["id"]): ExclusionReason.NOT_DEDUCTIBLE_CATEGORY}
    assert kept["is_tax_deductible"] is True


@pytest.mark.asyncio
async def test_duplicate_document_refs_are_reported_without_changing_the_deduction(client, db_session):
    shop = await shop_with_cash(client)
    cat = await make_category(client, shop)
    first = await spend(client, shop, cat, 1_000_000, when=vn(5, 5), document=("HOA_DON", "AB-123"))
    second = await spend(client, shop, cat, 2_000_000, when=vn(5, 6), document=("HOA_DON", "ab-123"), group="E")
    await spend(client, shop, cat, 500_000, when=vn(5, 7), document=("BANG_KE", "AB-123"))       # khác loại: không trùng
    await spend(client, shop, cat, 700_000, when=vn(5, 8), document=("HOA_DON", "AB-123"), group="NONE")
    await spend(client, shop, cat, 100_000, when=vn(5, 9), document=("HOA_DON", "ZZ-1"))
    collected = await collect_settlement(db_session, uuid.UUID(shop["store_id"]), Y, NONCASH_MIN, SettlementManual())

    (dup,) = collected.duplicate_document_refs
    assert (dup.document_type, dup.document_ref) == ("HOA_DON", "ab-123")
    assert set(dup.expense_ids) == {uuid.UUID(first["id"]), uuid.UUID(second["id"])}   # phiếu bị loại không tính
    assert dup.total_amount == Decimal(3_000_000)
    assert collected.settlement.expense_groups["D"] == Decimal(1_600_000)               # 1tr + 500k bảng kê + 100k; không đổi
    assert collected.settlement.expense_groups["E"] == Decimal(2_000_000)

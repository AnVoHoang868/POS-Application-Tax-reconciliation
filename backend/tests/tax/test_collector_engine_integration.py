"""Collector -> engine.compute trên dữ liệu thật (ca vàng B và D của spec 3.8 dựng bằng hóa đơn, phiếu chi thật)."""
import uuid
from decimal import Decimal

import pytest

from app.modules.tax.collector import collect_revenue_buckets, collect_settlement
from app.modules.tax.collector.types import SettlementManual
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import InputsIn, ProfileIn
from tests.m3_helpers import create_account
from tests.tax.source_helpers import (
    NONCASH_MIN, Y, make_category, make_product, rules_in, sell_at, shop_with_cash, spend, vn,
)

UNIT = 100_000_000  # giá một đơn vị hàng; doanh thu mỗi quý là bội của giá này


def _profile(method: str, *, pit_reduction: bool = True) -> ProfileIn:
    return ProfileIn(tax_year=Y, pit_method=method, provisional_mode="INDUSTRY_RATE_ON_REVENUE",
                     vat_reduction_enabled=False, pit_reduction_enabled=pit_reduction)


async def _sell_units(client, shop, product, month: int, units: int) -> None:
    await sell_at(client, shop, product, vn(month, 15), quantity=str(units))


@pytest.mark.asyncio
async def test_golden_case_b_from_real_invoices(client, db_session):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=UNIT, stock="30")
    for month, units in ((2, 4), (5, 5), (8, 6), (11, 5)):       # 400, 500, 600, 500 triệu theo từng quý
        await _sell_units(client, shop, product, month, units)
    store, rules = uuid.UUID(shop["store_id"]), await rules_in(db_session)

    buckets = await collect_revenue_buckets(db_session, store, Y, 4)
    result = compute(_profile("REVENUE_PERCENT"), rules, InputsIn(through_quarter=4, revenue=buckets))

    q1, q2, q3, q4 = result.quarters
    assert [q.revenue_cum for q in result.quarters] == [400_000_000, 900_000_000, 1_500_000_000, 2_000_000_000]
    assert (q3.vat_cum, q3.vat_period, q4.vat_cum, q4.vat_period) == (15_000_000, 15_000_000, 20_000_000, 5_000_000)
    assert (q3.pit_cum, q4.pit_cum) == (2_500_000, 5_000_000)
    assert (q3.pit_after_reduction_cum, q3.pit_after_reduction_period) == (1_750_000, 1_750_000)
    assert (q4.pit_after_reduction_cum, q4.pit_after_reduction_period) == (3_500_000, 1_750_000)
    assert (q1.vat_cum, q2.vat_cum, q1.pit_cum, q2.pit_cum) == (0, 0, 0, 0)
    codes = {(w.quarter, w.code) for w in result.warnings}
    assert (2, "NEAR_EXEMPT_THRESHOLD") in codes and (3, "EXEMPT_THRESHOLD_EXCEEDED") in codes
    assert not result.blocked


@pytest.mark.asyncio
async def test_golden_case_d_settlement_from_real_invoices_and_expenses(client, db_session):
    shop = await shop_with_cash(client)
    bank = await create_account(client, shop["admin"], opening_balance=1_000_000_000, account_type="BANK")
    # 20 đơn vị giá vốn 70 triệu + 10 đơn vị giá vốn 60 triệu = giá vốn 2 tỷ; doanh thu 900/700/800/600 triệu
    a = await make_product(client, shop["admin"], price=UNIT, stock="30", purchase_price=70_000_000)
    b = await make_product(client, shop["admin"], price=UNIT, stock="30", purchase_price=60_000_000)
    for month, product, units in ((1, a, 9), (4, a, 7), (7, a, 4), (8, b, 4), (11, b, 6)):
        await _sell_units(client, shop, product, month, units)
    category = await make_category(client, shop)
    await spend(client, shop, category, 400_000_000, account=bank, when=vn(6, 6), group="D")
    await spend(client, shop, category, 90_000_000, account=bank, when=vn(6, 7), document=("NONE", None), group="D")
    store, rules = uuid.UUID(shop["store_id"]), await rules_in(db_session)
    noncash_min = rules.params["NONCASH_PAYMENT_MIN"]
    assert noncash_min == NONCASH_MIN

    buckets = await collect_revenue_buckets(db_session, store, Y, 4)
    collected = await collect_settlement(db_session, store, Y, noncash_min,
                                         SettlementManual(pit_provisional_paid=Decimal(15_000_000)))
    result = compute(_profile("PROFIT_BASED", pit_reduction=False), rules,
                     InputsIn(through_quarter=4, revenue=buckets, settlement=collected.settlement))

    assert [q.revenue_cum for q in result.quarters] == [900_000_000, 1_600_000_000, 2_400_000_000, 3_000_000_000]
    assert [q.provisional_cum for q in result.quarters] == [0, 8_000_000, 12_000_000, 15_000_000]
    s = result.settlement
    assert (s.l09, s.l10, s.l11, s.l13) == (3_000_000_000, 2_400_000_000, 600_000_000, 90_000_000)
    assert s.l10_groups["A"] == 2_000_000_000 and s.l10_groups["D"] == 400_000_000
    assert (s.l15, s.l17, s.l18, s.l19, s.l20) == (15_000_000, 75_000_000, 0, 75_000_000, 0)
    assert [e.reason.value for e in collected.excluded_expenses] == ["NO_DOCUMENT"]   # 90 triệu thiếu chứng từ bị loại
    assert not result.blocked


@pytest.mark.asyncio
async def test_non_distribution_sales_reach_engine_and_block_it(client, db_session):
    shop = await shop_with_cash(client)
    goods = await make_product(client, shop["admin"], price=1_000_000, stock="5")
    service = await make_product(client, shop["admin"], price=500_000, stock="5",
                                 tax_category_code="SERVICES_CONSTRUCTION")
    await sell_at(client, shop, goods, vn(2, 2))
    await sell_at(client, shop, service, vn(2, 3))
    store, rules = uuid.UUID(shop["store_id"]), await rules_in(db_session)

    buckets = await collect_revenue_buckets(db_session, store, Y, 1)
    result = compute(_profile("REVENUE_PERCENT"), rules, InputsIn(through_quarter=1, revenue=buckets))

    assert result.blocked
    blocking = [w for w in result.warnings if w.code == "UNSUPPORTED_INDUSTRY"]
    assert [w.params["industry_code"] for w in blocking] == ["SERVICE_NO_MATERIAL"]


# Legacy PROFIT_BASED coverage: the method is off by default (spec 16 point 51), these tests need it on.
import pytest as _pytest  # noqa: E402

pytestmark = _pytest.mark.usefixtures("profit_method_on")

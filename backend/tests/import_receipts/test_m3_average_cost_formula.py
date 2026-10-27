"""M3-R1 / BR-PRD-06: giá vốn bình quân gia quyền di động tính từ số lượng × giá nhập, làm tròn MỘT lần ở kết quả cuối
(không dùng thành tiền dòng đã làm tròn). Sửa lỗi M3-B01 (QA M3-COST-07, 2026-10-27).
"""
from decimal import Decimal

import pytest
from httpx import AsyncClient

from app.modules.import_receipts.service import moving_average_cost
from tests.m3_helpers import (
    assert_invariants,
    create_product,
    create_receipt,
    create_supplier,
    get_product,
    line,
    receipt_payload,
    register_admin,
    simulate_stock_in,
)


# ---------------------------------------------------------------- hộp trắng: hàm thuần
@pytest.mark.parametrize("old_qty,old_cost,qty,price,expected", [
    # ví dụ đặc tả: tồn 10 giá vốn 80.000, nhập 10 giá 100.000 → 90.000
    ("10", 80_000, "10", 100_000, 90_000),
    # M3-B01: 0,003 @ 1 rồi 0,007 @ 3 → (0,003×1 + 0,007×3) ÷ 0,010 = 2,4 → 2 (trước đây: 0)
    ("0.003", 1, "0.007", 3, 2),
    # nửa lên: (1×1 + 1×2) ÷ 2 = 1,5 → 2
    ("1", 1, "1", 2, 2),
    # tồn cũ = 0 → giá vốn = giá nhập
    ("0", 123, "5", 456, 456),
    # tồn âm (không nên xảy ra) coi như không có tồn
    ("-1", 123, "5", 456, 456),
    # làm tròn một lần: (3×1.000 + 0,001×1.001) ÷ 3,001 = 999,667 → 1.000
    ("3", 1_000, "0.001", 1_001, 1_000),
])
def test_m3_r1_moving_average_cost_table(old_qty, old_cost, qty, price, expected):
    assert moving_average_cost(Decimal(old_qty), old_cost, Decimal(qty), price) == expected


def test_m3_r1_formula_does_not_use_rounded_line_amount():
    """Nếu dùng thành tiền đã làm tròn (round(0,021) = 0) giá vốn sẽ là 0; công thức đúng cho 2."""
    exact = moving_average_cost(Decimal("0.003"), 1, Decimal("0.007"), 3)
    via_rounded_amount = round((Decimal("0.003") * 1 + 0) / Decimal("0.010"))
    assert exact == 2 and via_rounded_amount != exact


# ---------------------------------------------------------------- tích hợp (DB thật)
@pytest.mark.asyncio
async def test_m3_b01_small_decimal_quantities_keep_cost_not_zero(client: AsyncClient):
    """Tái hiện đúng QA M3-COST-07: sản phẩm mới, nhập 0,003 @ 1 rồi 0,007 @ 3."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "0.003", 1)]))
    assert (await get_product(client, h, product["id"]))["average_cost"] == 1
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "0.007", 3)]))
    p = await get_product(client, h, product["id"])
    assert p["average_cost"] == 2 and float(p["stock_quantity"]) == 0.01
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_m3_r1_integer_quantities_match_specification_example(client: AsyncClient):
    """Số nguyên không đổi so với trước: tồn 10 giá vốn 80.000, nhập 10 giá 100.000 → 90.000."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 80_000)]))
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))
    assert (await get_product(client, h, product["id"]))["average_cost"] == 90_000


@pytest.mark.asyncio
async def test_m3_r1_same_product_twice_in_one_receipt_uses_running_cost(client: AsyncClient):
    """Hai dòng cùng sản phẩm trong một phiếu: dòng sau dùng tồn và giá vốn sau dòng trước."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await create_receipt(client, h, receipt_payload(
        supplier["id"], [line(product["id"], "0.003", 1), line(product["id"], "0.007", 3)]))
    p = await get_product(client, h, product["id"])
    assert p["average_cost"] == 2 and float(p["stock_quantity"]) == 0.01


@pytest.mark.asyncio
async def test_m3_r1_cancel_replays_cost_with_same_formula(client: AsyncClient):
    """Hủy phiếu phát lại giá vốn bằng cùng công thức (D-M3-04): hủy phiếu sau về đúng giá vốn sau phiếu trước,
    hủy luôn phiếu trước về giá vốn ban đầu; khi còn phiếu hiệu lực xen giữa thì phát lại cũng không dùng thành tiền làm tròn."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await simulate_stock_in(product["id"], "0.003")                        # tồn đầu 0,003 giá vốn 0
    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "0.003", 1)]))
    # (0,003×0 + 0,003×1) ÷ 0,006 = 0,5 → 1 (nửa lên)
    assert (await get_product(client, h, product["id"]))["average_cost"] == 1
    r2 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "0.007", 3)]))
    # (0,006×1 + 0,007×3) ÷ 0,013 = 2,0769 → 2
    assert (await get_product(client, h, product["id"]))["average_cost"] == 2
    res = await client.post(f"/api/v1/import-receipts/{r1['id']}/cancel", json={"reason": "huy phieu dau"}, headers=h)
    assert res.status_code == 200, res.text
    # như chưa từng có r1: tồn đầu 0,003 giá vốn 0, rồi nhập 0,007 @ 3 → (0,003×0 + 0,007×3) ÷ 0,010 = 2,1 → 2
    p = await get_product(client, h, product["id"])
    assert p["average_cost"] == 2 and float(p["stock_quantity"]) == 0.01
    res = await client.post(f"/api/v1/import-receipts/{r2['id']}/cancel", json={"reason": "huy not"}, headers=h)
    assert res.status_code == 200, res.text
    p = await get_product(client, h, product["id"])
    assert p["average_cost"] == 0 and float(p["stock_quantity"]) == 0.003
    await assert_invariants(admin["store_id"])

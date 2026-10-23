"""M5 - tính giá thuần túy (BR-POS-04, BR-POS-05): phân bổ tiền theo tỷ lệ."""
from decimal import Decimal
from types import SimpleNamespace

import pytest

from app.modules.pos.pricing import CartChild, CartLine, allocate_proportional, distribute_discount, quantity_weight


def test_allocation_sums_to_total_and_remainder_goes_to_largest():
    shares = allocate_proportional(100, [50, 30, 20])
    assert shares == [50, 30, 20]
    shares = allocate_proportional(10, [1, 1, 1])
    assert sum(shares) == 10 and shares == [4, 3, 3]  # dư dồn vào phần đầu khi bằng nhau
    shares = allocate_proportional(7, [10, 80, 10])
    assert sum(shares) == 7 and shares[1] == max(shares)


@pytest.mark.parametrize("total,weights", [(0, [5, 5]), (1, [3, 3, 3]), (999, [1, 2, 3, 4]), (5, [0, 0, 0])])
def test_allocation_is_exact(total, weights):
    assert sum(allocate_proportional(total, weights)) == total


def test_caps_prevent_a_share_from_exceeding_its_line():
    # 3 dòng 3 đồng, giảm 8: không dòng nào bị giảm quá 3
    shares = allocate_proportional(8, [3, 3, 3], caps=[3, 3, 3])
    assert sum(shares) == 8 and max(shares) <= 3


def test_empty_weights():
    assert allocate_proportional(10, []) == []


def test_quantity_weight_uses_thousandths():
    assert quantity_weight(Decimal("1.000")) == 1000 and quantity_weight(Decimal("0.250")) == 250


def _product(name="p"):
    return SimpleNamespace(name=name)


def _line(price: int, qty="1.000"):
    return CartLine(product=_product(), quantity=Decimal(qty), list_price=price, unit_price=price)


def test_discount_is_allocated_by_amount_and_lines_add_up():
    lines = [_line(100_000), _line(50_000), _line(30_000)]  # 180.000; giảm 10% + 20.000 = 38.000
    distribute_discount(lines, 38_000)
    assert sum(l.discount for l in lines) == 38_000
    assert sum(l.amount for l in lines) == 180_000 - 38_000
    assert lines[0].discount == max(l.discount for l in lines)  # dòng lớn nhất giảm nhiều nhất
    assert all(0 <= l.discount <= l.gross for l in lines)


def test_combo_price_is_split_by_component_list_price():
    combo = _line(300_000)
    combo.children = [
        CartChild(product=_product("a"), quantity=Decimal("1.000"), list_price=200_000),
        CartChild(product=_product("b"), quantity=Decimal("1.000"), list_price=100_000),
    ]
    distribute_discount([combo], 0)
    assert [c.amount for c in combo.children] == [200_000, 100_000]
    assert sum(c.amount for c in combo.children) == combo.amount == 300_000


def test_combo_discount_flows_down_to_children():
    combo = _line(300_000)
    combo.children = [
        CartChild(product=_product("a"), quantity=Decimal("1.000"), list_price=200_000),
        CartChild(product=_product("b"), quantity=Decimal("1.000"), list_price=100_000),
    ]
    distribute_discount([combo, _line(100_000)], 40_000)
    assert sum(c.amount for c in combo.children) == combo.amount
    assert sum(c.discount for c in combo.children) == combo.discount

"""Tính giá bán (thuần túy, không truy cập DB): phân bổ tiền theo tỷ lệ, giảm giá và combo.

Quy tắc: BR-POS-04 (giảm giá phân bổ theo tỷ lệ thành tiền, phần dư vào dòng lớn nhất) và
BR-POS-05 (giá combo phân bổ cho dòng con theo tỷ lệ giá niêm yết thành phần).
"""
from __future__ import annotations

from dataclasses import dataclass, field
from decimal import Decimal
from typing import Optional, Sequence

from app.db.models.product import Product
from app.services.ledger import round_vnd

QUANTITY_SCALE = Decimal("0.001")  # số lượng lưu theo NUMERIC(18,3)


def allocate_proportional(total: int, weights: Sequence[int], caps: Optional[Sequence[int]] = None) -> list[int]:
    """
    Chia `total` cho các phần theo tỷ lệ `weights`, tổng các phần luôn bằng đúng `total`.
    Phần dư làm tròn dồn vào phần có trọng số lớn nhất (phần đầu tiên khi bằng nhau); khi có `caps`,
    mỗi phần không vượt `caps[i]` và phần dư tràn sang phần lớn kế tiếp.
    Mọi trọng số bằng 0 được xem là chia đều.
    """
    if not weights:
        return []
    effective = list(weights) if sum(weights) > 0 else [1] * len(weights)
    weight_sum = sum(effective)
    shares = [total * w // weight_sum for w in effective]
    remainder = total - sum(shares)
    for index in sorted(range(len(effective)), key=lambda i: (-effective[i], i)):
        if remainder <= 0:
            break
        room = remainder if caps is None else min(remainder, caps[index] - shares[index])
        if room > 0:
            shares[index] += room
            remainder -= room
    return shares


def quantity_weight(quantity: Decimal) -> int:
    """Số lượng quy về số nguyên (đơn vị 0,001) để làm trọng số phân bổ."""
    return int((quantity / QUANTITY_SCALE).to_integral_value())


def line_amount(quantity: Decimal, unit_price: int) -> int:
    return round_vnd(quantity * unit_price)


@dataclass
class CartChild:
    """Thành phần của combo: mang doanh thu, thuế và kho (BR-POS-05)."""
    product: Product
    quantity: Decimal
    list_price: int
    discount: int = 0
    amount: int = 0

    @property
    def weight(self) -> int:
        return line_amount(self.quantity, self.list_price)


@dataclass
class CartLine:
    """Một dòng người bán chọn: hàng thường, hoặc combo khi có `children`."""
    product: Product
    quantity: Decimal
    list_price: int
    unit_price: int
    override_reason: Optional[str] = None
    serial: Optional[str] = None
    children: list[CartChild] = field(default_factory=list)
    discount: int = 0
    amount: int = 0

    @property
    def is_combo(self) -> bool:
        return bool(self.children)

    @property
    def gross(self) -> int:
        return line_amount(self.quantity, self.unit_price)


def cart_total(lines: Sequence[CartLine]) -> int:
    return sum(line.gross for line in lines)


def distribute_discount(lines: Sequence[CartLine], total_discount: int) -> None:
    """
    Phân bổ tổng giảm giá của hóa đơn cho từng dòng, rồi giá combo (sau giảm) cho các dòng con.
    Sau khi gọi: Σ amount của dòng hàng thường + dòng con combo = tổng tiền - tổng giảm (I-10).
    """
    grosses = [line.gross for line in lines]
    discounts = allocate_proportional(total_discount, grosses, caps=grosses)
    for line, discount in zip(lines, discounts):
        line.discount = discount
        line.amount = line.gross - discount
        if line.is_combo:
            weights = [child.weight for child in line.children]
            child_discounts = allocate_proportional(line.discount, weights)
            child_amounts = allocate_proportional(line.amount, weights)
            for child, child_discount, child_amount in zip(line.children, child_discounts, child_amounts):
                child.discount = child_discount
                child.amount = child_amount

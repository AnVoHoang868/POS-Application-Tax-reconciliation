"""Dựng giỏ hàng từ yêu cầu chốt đơn: kiểm sản phẩm bán được, giá, serial và bung combo (không ghi DB)."""
from __future__ import annotations

import uuid
from decimal import Decimal

from app.core.errors import AppError
from app.core.limits import MAX_MONEY_VND
from app.db.enum import ProductBusinessStatus, ProductType
from app.db.models.product import ComboComponent, Product
from app.modules.pos.actor import Actor
from app.modules.pos.pricing import QUANTITY_SCALE, CartChild, CartLine
from app.modules.pos.schemas import CheckoutItem

PRICE_OVERRIDE_FLAG = "price.override"


def _not_sellable(product: Product, reason: str) -> AppError:
    return AppError(
        "PRODUCT_NOT_SELLABLE", f"Sản phẩm {product.name} không thể bán.", 422,
        {"product_id": str(product.id), "reason": reason},
    )


def _require_sellable(product: Product) -> None:
    if product.is_deleted:
        raise _not_sellable(product, "DELETED")
    if product.business_status != ProductBusinessStatus.ON_SALE.value:
        raise _not_sellable(product, "STOP_SELLING")


def _amount_too_large(field: str) -> AppError:
    return AppError(
        "VALIDATION_FAILED", "Thành tiền của dòng hàng vượt quá giới hạn cho phép.", 400,
        {"fields": [{"field": field, "message": "amount_limit_exceeded"}], "max_amount": MAX_MONEY_VND},
    )


def _serial_for(product: Product, item: CheckoutItem, index: int) -> str | None:
    """Hàng có bảo hành bắt buộc serial cho từng đơn vị (số lượng 1); hàng khác bỏ qua serial (M5-R5)."""
    if not product.track_warranty:
        return None
    if item.quantity != Decimal("1.000"):
        raise AppError(
            "VALIDATION_FAILED", f"Sản phẩm {product.name} có bảo hành: mỗi serial một dòng, số lượng 1.", 400,
            {"fields": [{"field": f"items.{index}.quantity", "message": "must_be_one_for_serial"}]},
        )
    if not item.serial:
        raise AppError("SERIAL_REQUIRED", f"Sản phẩm {product.name} cần nhập serial/IMEI.", 422,
                       {"product_id": str(product.id)})
    return item.serial


def _combo_children(
    combo: Product, quantity: Decimal, components: list[ComboComponent], products: dict[uuid.UUID, Product],
) -> list[CartChild]:
    if not components:
        raise _not_sellable(combo, "EMPTY_COMBO")
    children = []
    for component in components:
        product = products[component.component_product_id]
        # BR-PRD-08: a component that is deleted or STOP_SELLING makes the whole combo unsellable
        _require_sellable(product)
        if product.track_warranty:
            raise _not_sellable(product, "COMBO_COMPONENT_REQUIRES_SERIAL")
        children.append(CartChild(
            product=product, quantity=(component.quantity * quantity).quantize(QUANTITY_SCALE),
            list_price=product.selling_price,
        ))
    return children


def build_cart(
    actor: Actor, items: list[CheckoutItem], products: dict[uuid.UUID, Product],
    components: dict[uuid.UUID, list[ComboComponent]],
) -> list[CartLine]:
    """Giá lấy từ sản phẩm (BR-POS-01); sửa giá cần cờ `price.override` và lý do."""
    lines: list[CartLine] = []
    seen_serials: set[tuple[uuid.UUID, str]] = set()
    for index, item in enumerate(items):
        product = products.get(item.product_id)
        if product is None:
            raise AppError("NOT_FOUND", "Không tìm thấy sản phẩm.", 404, {"product_id": str(item.product_id)})
        _require_sellable(product)

        unit_price = product.selling_price
        override_reason = None
        if item.price_override is not None:
            if not actor.can(PRICE_OVERRIDE_FLAG):
                raise AppError("PRICE_OVERRIDE_DENIED", "Bạn không có quyền sửa giá bán.", 403)
            unit_price = item.price_override.price
            override_reason = item.price_override.reason

        serial = _serial_for(product, item, index)
        if serial is not None:
            if (product.id, serial.lower()) in seen_serials:
                raise AppError("SERIAL_ALREADY_SOLD", f"Serial {serial} bị nhập trùng trong hóa đơn.", 409,
                               {"product_id": str(product.id), "serial": serial})
            seen_serials.add((product.id, serial.lower()))

        line = CartLine(
            product=product, quantity=item.quantity, list_price=product.selling_price, unit_price=unit_price,
            override_reason=override_reason, serial=serial,
        )
        if product.product_type == ProductType.COMBO.value:
            line.children = _combo_children(product, item.quantity, components.get(product.id, []), products)
        if line.gross > MAX_MONEY_VND:
            raise _amount_too_large(f"items.{index}.quantity")
        lines.append(line)
    return lines


def serial_pairs(lines: list[CartLine]) -> list[tuple[uuid.UUID, str]]:
    return [(line.product.id, line.serial) for line in lines if line.serial]

"""Giảm giá của hóa đơn: voucher, giảm thủ công và điểm tích lũy (BR-POS-03)."""
from __future__ import annotations

from dataclasses import dataclass
from typing import Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.models.voucher import Voucher
from app.modules.pos.actor import Actor
from app.modules.pos.schemas import CheckoutRequest
from app.services.loyalty import loyalty_config
from app.services.vouchers import ensure_voucher_usable

MANUAL_DISCOUNT_FLAG = "discount.manual"


@dataclass(frozen=True)
class AppliedDiscounts:
    voucher: Optional[Voucher] = None
    voucher_amount: int = 0
    manual_amount: int = 0
    manual_reason: Optional[str] = None
    loyalty_points: int = 0
    loyalty_amount: int = 0

    @property
    def total(self) -> int:
        return self.voucher_amount + self.manual_amount + self.loyalty_amount


def _manual_amount(actor: Actor, payload: CheckoutRequest, total_amount: int, store_settings: dict) -> int:
    manual = payload.manual_discount
    if manual is None:
        return 0
    if not actor.can(MANUAL_DISCOUNT_FLAG):
        raise AppError("DISCOUNT_DENIED", "Bạn không có quyền giảm giá thủ công.", 403)
    max_percent = store_settings.get("manual_discount_max_percent")
    if max_percent is not None:
        max_amount = int(total_amount * max_percent // 100)
        if manual.amount > max_amount:
            raise AppError("DISCOUNT_EXCEEDS_LIMIT", "Giảm giá thủ công vượt mức tối đa của cửa hàng.", 422,
                           {"max_amount": max_amount, "requested": manual.amount})
    return manual.amount


def _loyalty_amount(payload: CheckoutRequest, store_settings: dict) -> int:
    points = payload.loyalty_points_to_redeem
    if points == 0:
        return 0
    config = loyalty_config(store_settings)
    if payload.customer_id is None or not config.enabled:
        raise AppError("LOYALTY_NOT_AVAILABLE", "Cần chọn khách hàng và cửa hàng phải bật tích điểm để đổi điểm.", 422)
    return config.redeem_amount(points)


async def resolve_discounts(
    db: AsyncSession, actor: Actor, payload: CheckoutRequest, total_amount: int, store_settings: dict,
) -> AppliedDiscounts:
    """Máy chủ tự tính từng khoản giảm; tổng giảm không vượt tổng tiền hàng."""
    voucher = None
    voucher_amount = 0
    if payload.voucher_code:
        check = await ensure_voucher_usable(db, actor.store_id, payload.voucher_code, total_amount,
                                            payload.customer_id)
        voucher, voucher_amount = check.voucher, check.discount_amount

    manual_amount = _manual_amount(actor, payload, total_amount, store_settings)
    loyalty_amount = _loyalty_amount(payload, store_settings)
    applied = AppliedDiscounts(
        voucher=voucher, voucher_amount=voucher_amount, manual_amount=manual_amount,
        manual_reason=payload.manual_discount.reason if payload.manual_discount else None,
        loyalty_points=payload.loyalty_points_to_redeem, loyalty_amount=loyalty_amount,
    )
    if applied.total > total_amount:
        raise AppError("DISCOUNT_EXCEEDS_LIMIT", "Tổng giảm giá vượt tổng tiền hàng.", 422,
                       {"total_amount": total_amount, "discount_amount": applied.total})
    return applied

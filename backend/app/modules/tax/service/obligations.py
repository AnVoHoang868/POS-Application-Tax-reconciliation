"""Nghĩa vụ hóa đơn điện tử, tính khi đọc (ADR D-09, spec mục 4.4, 6 và 16 điểm 6). Hàm thuần: ngày hiện tại truyền vào.

Hộ phải dùng hóa đơn điện tử khi (a) doanh thu năm trước trên ngưỡng 1 tỷ: bắt buộc từ đầu năm, hạn đăng ký là
ngày đầu năm + 30 ngày [D]; hoặc (b) doanh thu lũy kế của năm lần đầu vượt 1 tỷ ở quý q: hạn là ngày cuối quý q +
30 ngày (ND141, kỳ tính thuế là quý). Đã đăng ký thì không còn hạn.
"""
from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
from datetime import date, timedelta
from decimal import Decimal

from app.modules.tax.engine.codes import ParamCode
from app.modules.tax.engine.periods import quarter_last_day
from app.modules.tax.engine.types import TaxResult
from app.modules.tax.rules.codes import ServiceParamCode
from app.modules.tax.service.codes import EinvoiceObligation
from app.modules.tax.service.inputs import TaxContext


@dataclass(frozen=True, slots=True)
class ObligationInput:
    tax_year: int
    cumulative_revenue: Sequence[Decimal]  # R(1)..R(q hiện tại)
    prior_year_revenue: Decimal | None
    registered: bool
    exempt_threshold: Decimal
    register_days: int
    today: date


@dataclass(frozen=True, slots=True)
class Obligation:
    status: EinvoiceObligation
    deadline: date | None  # chỉ có khi đang chờ đăng ký
    overdue: bool


def _required_deadline(item: ObligationInput) -> date | None:
    """Hạn đăng ký nếu hộ thuộc diện bắt buộc; None nếu chưa bắt buộc."""
    window = timedelta(days=item.register_days)
    if item.prior_year_revenue is not None and item.prior_year_revenue > item.exempt_threshold:
        return date(item.tax_year, 1, 1) + window
    for quarter, total in enumerate(item.cumulative_revenue, start=1):
        if total > item.exempt_threshold:
            return quarter_last_day(item.tax_year, quarter) + window
    return None


def evaluate_obligation(item: ObligationInput) -> Obligation:
    deadline = _required_deadline(item)
    if deadline is None:
        status = EinvoiceObligation.OPTIONAL_REGISTERED if item.registered else EinvoiceObligation.NOT_REQUIRED
        return Obligation(status, None, False)
    if item.registered:
        return Obligation(EinvoiceObligation.REGISTERED, None, False)
    return Obligation(EinvoiceObligation.REQUIRED_PENDING_REGISTRATION, deadline, item.today > deadline)


def obligation_of(ctx: TaxContext, result: TaxResult, today: date) -> Obligation:
    """Nghĩa vụ của cửa hàng trong năm của `ctx`: doanh thu lũy kế lấy từ kết quả engine, cùng doanh thu năm
    trước và sự kiện đăng ký."""
    return evaluate_obligation(ObligationInput(
        tax_year=ctx.tax_year,
        cumulative_revenue=[Decimal(q.revenue_cum) for q in result.quarters],
        prior_year_revenue=ctx.prior.amount,
        registered=ctx.einvoice_registered,
        exempt_threshold=ctx.rules.params[ParamCode.EXEMPT_THRESHOLD],
        register_days=int(ctx.rules.params[ServiceParamCode.EINVOICE_REGISTER_DAYS]),
        today=today,
    ))

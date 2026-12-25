"""Nối collector và bộ luật thành đầu vào engine (ADR-M11-0001 mục 2.1, 7). Chỉ đọc, không ghi.

Ngày hiệu lực của chương trình giảm thuế nằm trong `RuleSetIn.reductions`; engine không đọc đồng hồ, còn "hôm
nay" do người gọi truyền vào.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import date
from decimal import Decimal
from typing import NamedTuple, Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import EinvoiceRegistrationStatus
from app.db.models.einvoice import EinvoiceProviderConfig
from app.db.models.tax import TaxProfile
from app.modules.tax.collector import collect_revenue_buckets
from app.modules.tax.engine.codes import ParamCode, PitMethod, ProvisionalMode
from app.modules.tax.engine.periods import QUARTERS_PER_YEAR, quarter_last_day, quarter_of
from app.modules.tax.engine.types import InputsIn, ProfileIn, RevenueBucket, RuleSetIn
from app.modules.tax.rules.repository import load_rule_set
from app.modules.tax.service.codes import PriorRevenueSource, TaxErrorCode
from app.modules.tax.service.defaults import (
    DEFAULT_PIT_METHOD, DEFAULT_PIT_REDUCTION_ENABLED, DEFAULT_PROVISIONAL_MODE, DEFAULT_VAT_REDUCTION_ENABLED,
)

MIN_TAX_YEAR = 2026
MAX_TAX_YEAR = 2100


class PriorRevenue(NamedTuple):
    amount: Decimal | None
    source: PriorRevenueSource
    system: Decimal | None = None  # what the system's own data says, shown beside the amount in use


@dataclass(frozen=True, slots=True)
class TaxContext:
    """Mọi thứ cần để tính một năm đến quý hiện tại."""

    tax_year: int
    through_quarter: int
    profile_row: Optional[TaxProfile]
    profile: ProfileIn
    rules: RuleSetIn
    buckets: tuple[RevenueBucket, ...]
    prior: PriorRevenue
    einvoice_registered: bool

    @property
    def inputs(self) -> InputsIn:
        return InputsIn(through_quarter=self.through_quarter, revenue=self.buckets)


# Kiểm tra năm thuế nằm trong khoảng cho phép; sai thì lỗi 400.
def check_tax_year(year: int) -> None:
    if not MIN_TAX_YEAR <= year <= MAX_TAX_YEAR:
        raise AppError(TaxErrorCode.TAX_PERIOD_INVALID, "Năm thuế không hợp lệ", 400,
                       {"min_year": MIN_TAX_YEAR, "max_year": MAX_TAX_YEAR})


# Quý cuối cần tính: năm đã qua tính đủ 4 quý, năm hiện tại đến quý của hôm nay.
def through_quarter_of(year: int, today: date) -> int:
    """Quý cuối được tính: năm đã qua tính đủ 4, năm hiện tại đến quý của hôm nay, năm tương lai chỉ Q1."""
    if year < today.year:
        return QUARTERS_PER_YEAR
    return quarter_of(today) if year == today.year else 1


# Đổi hồ sơ trong CSDL sang ProfileIn của engine; chưa có hồ sơ thì dùng mặc định (không ghi gì).
def profile_in(row: Optional[TaxProfile], year: int) -> ProfileIn:
    """Hồ sơ cho engine (ép về enum, giá trị lạ là ValueError); chưa có hồ sơ thì dùng mặc định (không ghi)."""
    if row is None:
        return ProfileIn(tax_year=year, pit_method=DEFAULT_PIT_METHOD, provisional_mode=DEFAULT_PROVISIONAL_MODE,
                         vat_reduction_enabled=DEFAULT_VAT_REDUCTION_ENABLED,
                         pit_reduction_enabled=DEFAULT_PIT_REDUCTION_ENABLED)
    return ProfileIn(tax_year=year, pit_method=PitMethod(row.pit_method),
                     provisional_mode=ProvisionalMode(row.provisional_mode),
                     vat_reduction_enabled=row.vat_reduction_enabled, pit_reduction_enabled=row.pit_reduction_enabled)


# Đọc hồ sơ thuế của cửa hàng cho một năm.
async def find_profile(db: AsyncSession, store_id: uuid.UUID, year: int) -> Optional[TaxProfile]:
    return await db.scalar(select(TaxProfile).where(TaxProfile.store_id == store_id, TaxProfile.tax_year == year))


# Lấy trần doanh thu của phương pháp % từ bộ luật hiệu lực cuối năm.
async def pct_max_for(db: AsyncSession, year: int) -> Decimal:
    """`PCT_METHOD_MAX` của bộ luật hiệu lực ở cuối năm `year` (một ngày chuẩn cho cả GET và PUT hồ sơ)."""
    rules = await load_rule_set(db, date(year, 12, 31))
    return rules.params[ParamCode.PCT_METHOD_MAX]


# Doanh thu năm trước = số lớn hơn giữa dữ liệu hệ thống và số hộ tự nhập.
async def resolve_prior_revenue(
    db: AsyncSession, store_id: uuid.UUID, year: int, manual: Decimal | None,
) -> PriorRevenue:
    """Doanh thu năm trước = max(dữ liệu hệ thống, số nhập tay) khi có cả hai (bảo thủ về nghĩa vụ: cửa hàng mới
    dùng POS giữa năm trước không bị bỏ sót); chỉ có một thì dùng số đó. Dữ liệu = có hóa đơn hoặc phiếu trả."""
    buckets = await collect_revenue_buckets(db, store_id, year - 1, QUARTERS_PER_YEAR)
    data = sum((b.revenue for b in buckets), Decimal(0)) if buckets else None
    if data is None and manual is None:
        return PriorRevenue(None, PriorRevenueSource.NONE)
    if manual is None or (data is not None and data >= manual):
        return PriorRevenue(data, PriorRevenueSource.DATA, data)
    return PriorRevenue(manual, PriorRevenueSource.MANUAL, data)


# Cửa hàng đã đăng ký hóa đơn điện tử và được chấp nhận chưa.
async def is_einvoice_registered(db: AsyncSession, store_id: uuid.UUID) -> bool:
    status = await db.scalar(select(EinvoiceProviderConfig.registration_status).where(
        EinvoiceProviderConfig.store_id == store_id))
    return status == EinvoiceRegistrationStatus.ACCEPTED


# Gom mọi đầu vào cần để tính thuế: hồ sơ, bộ luật hiệu lực cuối quý, bucket doanh thu, doanh thu năm trước.
# Sau bước này engine không đọc CSDL nữa.
async def load_context(
    db: AsyncSession, store_id: uuid.UUID, year: int, today: date, through_quarter: Optional[int] = None,
) -> TaxContext:
    """`through_quarter` overrides the quarter derived from `today` (declarations name their own period)."""
    check_tax_year(year)
    through = through_quarter if through_quarter is not None else through_quarter_of(year, today)
    row = await find_profile(db, store_id, year)
    manual = row.prior_year_revenue if row is not None else None
    return TaxContext(
        tax_year=year, through_quarter=through, profile_row=row, profile=profile_in(row, year),
        rules=await load_rule_set(db, quarter_last_day(year, through)),
        buckets=await collect_revenue_buckets(db, store_id, year, through),
        prior=await resolve_prior_revenue(db, store_id, year, manual),
        einvoice_registered=await is_einvoice_registered(db, store_id),
    )

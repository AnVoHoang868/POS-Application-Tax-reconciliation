"""Hằng số bộ luật HKD_2026_V1 (ADR-M11-0001 mục 3.1, spec m11 3.2 và 3.7).

Chỉ là dữ liệu. Môi trường nâng cấp nhận cùng dữ liệu và cùng `RULE_SET_ID` từ migration `m7c9e1a3b5d7` (viết thẳng,
không import file này); `seed_tax_rule_sets` nạp từ file này cho test và cài mới. Hai nơi được giữ khớp bởi
`tests/tax/test_rules_seed.py` (hằng số và DB seed so với bảng tra viết tay) và `tests/tax/test_tax_rules_migration.py`
(view bộ luật của DB đã migrate bằng của DB seed).
PIT_REDUCTION_30: `valid_from` 2026-10-29 theo chủ dự án (ADR 3.1 ghi 2026-01-01). Cố ý engine chỉ xét NĂM: chương trình
áp cho kỳ tính thuế 2026 và 2027 theo ND398 (`applies_to_tax_years`); `valid_from` KHÔNG dùng để lọc theo ngày.
Mọi ngưỡng ghi `verification = "N"` là chuẩn tắc theo nguồn; `WARN_RATIO` là "A" (cần kế toán xác nhận).
"""

import uuid
from dataclasses import dataclass
from datetime import date
from decimal import Decimal

from app.modules.tax.rules.codes import (
    IndustryCode,
    ParamCode,
    ParamUnit,
    ReductionCode,
    ReturnPeriodMode,
    RuleSetStatus,
    ServiceParamCode,
    Verification,
)

RULE_SET_ID = uuid.UUID("019a5e00-0000-7000-8000-00000000d201")  # phải bằng id trong migration m7c9e1a3b5d7
RULE_SET_CODE = "HKD_2026_V1"
EFFECTIVE_FROM = date(2026, 1, 1)
EFFECTIVE_TO: date | None = None
STATUS = RuleSetStatus.ACTIVE
RETURN_PERIOD_MODE = ReturnPeriodMode.RETURN_DATE
NOTE = "Bộ luật hộ kinh doanh năm 2026 (L48, L109, ND68, ND141, ND398, ND174)."


@dataclass(frozen=True, slots=True)
class RateSeed:
    industry_code: str
    name: str
    vat_rate: Decimal | None
    pit_rate: Decimal
    vat_source_ref: str | None
    pit_source_ref: str
    verification: str
    supported_v1: bool


@dataclass(frozen=True, slots=True)
class ParamSeed:
    code: str
    value: Decimal
    unit: str
    source_ref: str
    verification: str


@dataclass(frozen=True, slots=True)
class ProgramSeed:
    code: str
    rate: Decimal
    valid_from: date
    valid_to: date
    enabled_default: bool
    conditions: dict[str, object]
    source_ref: str
    verification: str


_PIT_REF = "L109 Điều 7.3"
_N = Verification.N.value

RATES: tuple[RateSeed, ...] = (
    RateSeed(IndustryCode.DISTRIBUTION, "Phân phối, cung cấp hàng hóa",
             Decimal("0.0100"), Decimal("0.0050"), "L48 Điều 12.2.b1", _PIT_REF, _N, True),
    RateSeed(IndustryCode.SERVICE_NO_MATERIAL, "Dịch vụ, xây dựng không bao thầu nguyên vật liệu",
             Decimal("0.0500"), Decimal("0.0200"), "L48 Điều 12.2.b2", _PIT_REF, _N, False),
    RateSeed(IndustryCode.LEASING, "Cho thuê tài sản (trừ bất động sản)",
             None, Decimal("0.0500"), None, _PIT_REF, _N, False),
    RateSeed(IndustryCode.MANUFACTURING, "Sản xuất, vận tải, dịch vụ gắn với hàng hóa, xây dựng có bao thầu",
             Decimal("0.0300"), Decimal("0.0150"), "L48 Điều 12.2.b3", _PIT_REF, _N, False),
    RateSeed(IndustryCode.DIGITAL_CONTENT, "Nội dung thông tin số về giải trí, trò chơi, phim, ảnh, nhạc, quảng cáo số",
             None, Decimal("0.0500"), None, _PIT_REF, _N, False),
    RateSeed(IndustryCode.OTHER, "Hoạt động kinh doanh khác",
             Decimal("0.0200"), Decimal("0.0100"), "L48 Điều 12.2.b4", _PIT_REF, _N, False),
)

PARAMS: tuple[ParamSeed, ...] = (
    ParamSeed(ParamCode.EXEMPT_THRESHOLD, Decimal(1_000_000_000), ParamUnit.VND, "ND141 Điều 1; ND68 Điều 3, 4", _N),
    ParamSeed(ParamCode.PCT_METHOD_MAX, Decimal(3_000_000_000), ParamUnit.VND, "ND68 Điều 4.5", _N),
    ParamSeed(ParamCode.PIT_REDUCTION_MAX_REVENUE, Decimal(10_000_000_000), ParamUnit.VND, "ND398", _N),
    ParamSeed(ParamCode.PROFIT_PIT_RATE, Decimal("0.15"), ParamUnit.RATE, "L109 Điều 7", _N),
    ParamSeed(ParamCode.SETTLEMENT_SMALL_EXEMPT, Decimal(50_000), ParamUnit.VND,
              "TT89 PL I mẫu 02/CNKD-TNCN-QTT [18]", _N),
    ParamSeed(ServiceParamCode.NONCASH_PAYMENT_MIN, Decimal(5_000_000), ParamUnit.VND, "ND68 Điều 6", _N),
    ParamSeed(ServiceParamCode.EINVOICE_REGISTER_DAYS, Decimal(30), ParamUnit.DAYS,
              "ND141 Điều 1 (khoản 5 Điều 8 ND68)", _N),
    ParamSeed(ParamCode.WARN_RATIO, Decimal("0.8"), ParamUnit.RATE, "m11-spec mục 6", Verification.A.value),
)

PROGRAMS: tuple[ProgramSeed, ...] = (
    ProgramSeed(ReductionCode.PIT_REDUCTION_30, Decimal("0.30"), date(2026, 10, 29), date(2027, 12, 31), True,
                {"max_revenue_param": ParamCode.PIT_REDUCTION_MAX_REVENUE.value, "applies_to_tax_years": [2026, 2027]},
                "ND398", _N),
    ProgramSeed(ReductionCode.VAT_REDUCTION_20, Decimal("0.20"), date(2025, 7, 1), date(2026, 12, 31), False,
                {"line_flag": "vat_reduction_eligible", "requires": "einvoice_issued_noted"}, "ND174 Điều 1, 2", _N),
)

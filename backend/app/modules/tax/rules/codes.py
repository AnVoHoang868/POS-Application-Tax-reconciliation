"""Mã dùng chung của M11. Mã đã có trong engine được import lại, không chép (ADR-M11-0001 2.1)."""

from enum import StrEnum

from app.modules.tax.engine.codes import (
    EXPENSE_GROUPS,
    ParamCode,
    PeriodType,
    PitMethod,
    ProvisionalMode,
    ReductionCode,
    WarningCode,
)

__all__ = [
    "EXPENSE_GROUPS",
    "IndustryCode",
    "ParamCode",
    "ParamUnit",
    "PeriodType",
    "PitMethod",
    "ProvisionalMode",
    "ReductionCode",
    "ReturnPeriodMode",
    "RuleSetStatus",
    "ServiceParamCode",
    "Verification",
    "WarningCode",
]


class IndustryCode(StrEnum):
    DISTRIBUTION = "DISTRIBUTION"
    SERVICE_NO_MATERIAL = "SERVICE_NO_MATERIAL"
    LEASING = "LEASING"
    MANUFACTURING = "MANUFACTURING"
    DIGITAL_CONTENT = "DIGITAL_CONTENT"
    OTHER = "OTHER"


class ServiceParamCode(StrEnum):
    """Tham số luật mà engine không dùng (chỉ service và hóa đơn điện tử đọc)."""

    NONCASH_PAYMENT_MIN = "NONCASH_PAYMENT_MIN"
    EINVOICE_REGISTER_DAYS = "EINVOICE_REGISTER_DAYS"


class RuleSetStatus(StrEnum):
    DRAFT = "DRAFT"
    ACTIVE = "ACTIVE"
    RETIRED = "RETIRED"


class ReturnPeriodMode(StrEnum):
    RETURN_DATE = "RETURN_DATE"
    ORIGINAL_SALE_DATE = "ORIGINAL_SALE_DATE"


class ParamUnit(StrEnum):
    VND = "VND"
    RATE = "RATE"
    DAYS = "DAYS"


class Verification(StrEnum):
    """Mức xác minh nguồn: N chuẩn tắc, U chưa xác minh, S suy luận, D thiết kế, A giả định cần kế toán xác nhận."""

    N = "N"
    U = "U"
    S = "S"
    D = "D"
    A = "A"

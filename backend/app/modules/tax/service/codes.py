"""Mã của tầng service M11: mã lỗi, mã cảnh báo (ngoài engine, ADR 5.4) và các giá trị phân loại trả cho API."""
from enum import StrEnum


class TaxErrorCode(StrEnum):
    """Mã lỗi riêng M11 (ADR 7.5, L-1 của security)."""

    TAX_PERIOD_INVALID = "TAX_PERIOD_INVALID"
    TAX_METHOD_LOCKED = "TAX_METHOD_LOCKED"
    TAX_PERIOD_FINALIZED = "TAX_PERIOD_FINALIZED"


class ServiceWarningCode(StrEnum):
    """Cảnh báo do service phát (engine có `WarningCode` riêng)."""

    PROFILE_MISSING = "PROFILE_MISSING"
    PRIOR_YEAR_REVENUE_MISSING = "PRIOR_YEAR_REVENUE_MISSING"
    EINVOICE_REGISTRATION_REQUIRED = "EINVOICE_REGISTRATION_REQUIRED"
    EINVOICE_REGISTRATION_OVERDUE = "EINVOICE_REGISTRATION_OVERDUE"
    SNAPSHOT_RATE_MISMATCH = "SNAPSHOT_RATE_MISMATCH"
    EXPENSES_EXCLUDED = "EXPENSES_EXCLUDED"
    DUPLICATE_DOCUMENT_REF = "DUPLICATE_DOCUMENT_REF"
    METHOD_CONFLICT = "METHOD_CONFLICT"


class EinvoiceObligation(StrEnum):
    """`einvoice_status` tính khi đọc (spec 16 điểm 6)."""

    NOT_REQUIRED = "NOT_REQUIRED"
    OPTIONAL_REGISTERED = "OPTIONAL_REGISTERED"
    REQUIRED_PENDING_REGISTRATION = "REQUIRED_PENDING_REGISTRATION"
    REGISTERED = "REGISTERED"


class MethodSource(StrEnum):
    CHOSEN = "CHOSEN"
    FORCED_OVER_3B = "FORCED_OVER_3B"


class RevenueGroup(StrEnum):
    """Nhóm hiện tại theo doanh thu lũy kế: không chịu thuế, phương pháp thuế đầy đủ, ngoài phạm vi."""

    UP_TO_EXEMPT = "UP_TO_EXEMPT"
    ABOVE_EXEMPT = "ABOVE_EXEMPT"
    OVER_PCT_MAX = "OVER_PCT_MAX"


class PriorRevenueSource(StrEnum):
    DATA = "DATA"
    MANUAL = "MANUAL"
    NONE = "NONE"

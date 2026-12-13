"""Mã của tầng service M11: mã lỗi, mã cảnh báo (ngoài engine, ADR 5.4) và các giá trị phân loại trả cho API."""
from enum import StrEnum


class TaxErrorCode(StrEnum):
    """Mã lỗi riêng M11 (ADR 7.5, L-1 của security)."""

    TAX_PERIOD_INVALID = "TAX_PERIOD_INVALID"
    TAX_METHOD_LOCKED = "TAX_METHOD_LOCKED"
    TAX_PERIOD_FINALIZED = "TAX_PERIOD_FINALIZED"
    # S5: declarations (ADR 7.5)
    TAX_PROFILE_REQUIRED = "TAX_PROFILE_REQUIRED"
    TAX_PERIOD_NOT_ENDED = "TAX_PERIOD_NOT_ENDED"
    TAX_DECLARATION_NOT_APPLICABLE = "TAX_DECLARATION_NOT_APPLICABLE"
    TAX_OUT_OF_SCOPE = "TAX_OUT_OF_SCOPE"
    TAX_DECLARATION_FINALIZED = "TAX_DECLARATION_FINALIZED"
    TAX_DECLARATION_NOT_FINALIZED = "TAX_DECLARATION_NOT_FINALIZED"
    TAX_DRAFT_EXISTS = "TAX_DRAFT_EXISTS"
    TAX_DRAFT_STALE = "TAX_DRAFT_STALE"
    TAX_NOT_LATEST_AMENDMENT = "TAX_NOT_LATEST_AMENDMENT"
    TAX_PROFIT_METHOD_UNSUPPORTED = "TAX_PROFIT_METHOD_UNSUPPORTED"  # 422: PROFIT_BASED switched off (scope decision)
    TAX_RULE_SET_MISSING = "TAX_RULE_SET_MISSING"  # 500: the rule set the engine used is not stored (data problem)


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
    SOURCE_CHANGED_AFTER_FINALIZE = "SOURCE_CHANGED_AFTER_FINALIZE"
    # Q-I (spec 16): informational cross-checks of the annual settlement, never blocking
    EXPENSE_EXCEEDS_REVENUE = "EXPENSE_EXCEEDS_REVENUE"
    DEDUCTION_OVERLAP_COGS = "DEDUCTION_OVERLAP_COGS"
    # M10 "to review" list (BR-TAX-04, BR-REC-09): bank data that may hide revenue; figures are never changed
    BANK_LINES_UNRESOLVED = "BANK_LINES_UNRESOLVED"
    MANUAL_PAYMENTS_UNVERIFIED = "MANUAL_PAYMENTS_UNVERIFIED"
    OTHER_INCOME_UNCLASSIFIED = "OTHER_INCOME_UNCLASSIFIED"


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


class ScopeStatus(StrEnum):
    """`scope_status` of the profile and summary views."""

    IN_SCOPE = "IN_SCOPE"
    OUT_OF_SCOPE = "OUT_OF_SCOPE"


class ScopeReason(StrEnum):
    """`scope_reason` when out of scope. FORCED_OVER_3B and LOCKED mirror `LockReason` (method_policy)."""

    FORCED_OVER_3B = "FORCED_OVER_3B"
    LOCKED = "LOCKED"
    STORED_PROFIT_BASED = "STORED_PROFIT_BASED"

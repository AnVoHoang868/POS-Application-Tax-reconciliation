"""Bảng tra viết tay từ spec m11 3.2, 3.7 và ADR-M11-0001 3.1 (không đọc từ hằng số seed hay migration)."""
from decimal import Decimal

D = Decimal
# industry_code: (vat_rate, pit_rate, supported_v1)
SPEC_RATES = {
    "DISTRIBUTION": (D("0.01"), D("0.005"), True),
    "SERVICE_NO_MATERIAL": (D("0.05"), D("0.02"), False),
    "LEASING": (None, D("0.05"), False),
    "MANUFACTURING": (D("0.03"), D("0.015"), False),
    "DIGITAL_CONTENT": (None, D("0.05"), False),
    "OTHER": (D("0.02"), D("0.01"), False),
}
# ADR 3.1: b1 phân phối, b2 dịch vụ, b3 sản xuất, b4 khác; ngành chưa xác minh VAT không có nguồn VAT
VAT_SOURCE_REFS = {
    "DISTRIBUTION": "L48 Điều 12.2.b1",
    "SERVICE_NO_MATERIAL": "L48 Điều 12.2.b2",
    "LEASING": None,
    "MANUFACTURING": "L48 Điều 12.2.b3",
    "DIGITAL_CONTENT": None,
    "OTHER": "L48 Điều 12.2.b4",
}
PIT_SOURCE_REF = "L109 Điều 7.3"
SPEC_PARAMS = {
    "EXEMPT_THRESHOLD": (D(1_000_000_000), "VND"),
    "PCT_METHOD_MAX": (D(3_000_000_000), "VND"),
    "PIT_REDUCTION_MAX_REVENUE": (D(10_000_000_000), "VND"),
    "PROFIT_PIT_RATE": (D("0.15"), "RATE"),
    "SETTLEMENT_SMALL_EXEMPT": (D(50_000), "VND"),
    "NONCASH_PAYMENT_MIN": (D(5_000_000), "VND"),
    "EINVOICE_REGISTER_DAYS": (D(30), "DAYS"),
    "WARN_RATIO": (D("0.8"), "RATE"),
}
PARAM_SOURCE_REFS = {
    "EXEMPT_THRESHOLD": "ND141 Điều 1; ND68 Điều 3, 4",
    "PCT_METHOD_MAX": "ND68 Điều 4.5",
    "PIT_REDUCTION_MAX_REVENUE": "ND398",
    "PROFIT_PIT_RATE": "L109 Điều 7",
    "SETTLEMENT_SMALL_EXEMPT": "TT89 PL I mẫu 02/CNKD-TNCN-QTT [18]",
    "NONCASH_PAYMENT_MIN": "ND68 Điều 6",
    "EINVOICE_REGISTER_DAYS": "ND141 Điều 1 (khoản 5 Điều 8 ND68)",
    "WARN_RATIO": "m11-spec mục 6",
}
# code: (source_ref, conditions)
PROGRAM_REFS = {
    "PIT_REDUCTION_30": (
        "ND398", {"max_revenue_param": "PIT_REDUCTION_MAX_REVENUE", "applies_to_tax_years": [2026, 2027]}),
    "VAT_REDUCTION_20": (
        "ND174 Điều 1, 2", {"line_flag": "vat_reduction_eligible", "requires": "einvoice_issued_noted"}),
}
CATEGORY_INDUSTRY = {
    "DISTRIBUTION_GOODS": "DISTRIBUTION",
    "SERVICES_CONSTRUCTION": "SERVICE_NO_MATERIAL",
    "MANUFACTURING_TRANSPORT": "MANUFACTURING",
    "OTHER_ACTIVITIES": "OTHER",
}
RULE_SET_ID = "019a5e00-0000-7000-8000-00000000d201"


def refs_of_view(view: dict) -> tuple[dict, dict, dict, dict]:
    """(vat_source_ref theo ngành, pit_source_ref theo ngành, source_ref theo tham số, (source_ref, conditions) theo chương trình)."""
    return (
        {i["industry_code"]: i["vat_source_ref"] for i in view["industries"]},
        {i["industry_code"]: i["pit_source_ref"] for i in view["industries"]},
        {p["code"]: p["source_ref"] for p in view["parameters"]},
        {g["code"]: (g["source_ref"], g["conditions"]) for g in view["reduction_programs"]},
    )


EXPECTED_REFS = (
    VAT_SOURCE_REFS, {code: PIT_SOURCE_REF for code in SPEC_RATES}, PARAM_SOURCE_REFS, PROGRAM_REFS,
)

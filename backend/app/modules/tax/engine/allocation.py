"""Phân bổ khoản trừ 1 tỷ giữa các ngành, tham lam theo thuế suất giảm dần (spec 3.5, R8)."""

from collections.abc import Mapping
from decimal import Decimal

from app.modules.tax.engine.decimals import ZERO


# Chia khoản trừ 1 tỷ cho các ngành; ngành thuế suất TNCN cao được trừ trước, bằng nhau thì theo mã ngành.
# Hộ một ngành thì khoản trừ vào thẳng ngành đó.
def allocate_deduction(
    revenue_by_industry: Mapping[str, Decimal],
    pit_rates: Mapping[str, Decimal],
    total_deduction: Decimal,
) -> dict[str, Decimal]:
    """Trả khoản trừ cho từng ngành; ngành thuế suất cao được trừ trước, bằng nhau thì theo mã."""
    remaining = total_deduction
    deductions: dict[str, Decimal] = {}
    for code in sorted(revenue_by_industry, key=lambda c: (-pit_rates[c], c)):
        used = min(remaining, max(ZERO, revenue_by_industry[code]))
        deductions[code] = used
        remaining -= used
    return deductions

"""Làm tròn VNĐ (spec 3.1, ADR 5.3). Cùng logic `ledger.round_vnd`."""

from decimal import ROUND_HALF_UP, Decimal

from app.modules.tax.engine.decimals import ONE


# Làm tròn nửa lên về đồng nguyên (2,5 thành 3), cùng cách với sổ cái; không dùng làm tròn ngân hàng.
def round_half_up(value: Decimal) -> int:
    """Làm tròn nửa lên về đồng nguyên."""
    return int(value.quantize(ONE, rounding=ROUND_HALF_UP))

"""Helpers shared by the books: VN day windows, labels, rounding."""
from __future__ import annotations

from datetime import date, datetime
from decimal import Decimal

from app.db.enum import PitExpenseGroup
from app.modules.tax.engine.rounding import round_half_up
from app.modules.tax.rules.hkd_2026_v1 import RATES
from app.services.ledger import vn_date, vn_day_start_utc, vn_next_day_start_utc

SIGNATURE_NOTE = "Người đại diện hộ kinh doanh ký, ghi rõ họ tên, đóng dấu nếu có"
NO_RULES_NOTE = "Chưa có thuế suất cho kỳ này (không có bộ luật thuế hiệu lực): sổ không có dòng thuế."
_INDUSTRY_NAMES = {str(seed.industry_code): seed.name for seed in RATES}

# One label per deductible group (PitExpenseGroup.NONE is not a group of the form).
EXPENSE_GROUP_LABELS = {
    PitExpenseGroup.A: "a) Chi phí nguyên liệu, vật liệu, nhiên liệu, năng lượng, hàng hóa",
    PitExpenseGroup.B: "b) Chi phí tiền lương, tiền công, phụ cấp, bảo hiểm bắt buộc",
    PitExpenseGroup.C: "c) Chi phí khấu hao tài sản cố định",
    PitExpenseGroup.D: "d) Chi phí dịch vụ mua ngoài",
    PitExpenseGroup.DD: "đ) Chi phí lãi vay vốn sản xuất kinh doanh",
    PitExpenseGroup.E: "e) Các khoản chi khác phục vụ trực tiếp hoạt động kinh doanh",
}


def vn_window(start: date, end: date) -> tuple[datetime, datetime]:
    """[00:00 VN of `start`, 00:00 VN of the day after `end`) in UTC."""
    return vn_day_start_utc(start), vn_next_day_start_utc(end)


def day_text(moment: datetime) -> str:
    """ISO date of a moment in Vietnam time."""
    return vn_date(moment).isoformat()


def industry_label(code: str) -> str:
    return _INDUSTRY_NAMES.get(code, code)


def percent_text(rate: Decimal | None) -> str:
    if rate is None:
        return "chưa có thuế suất"
    return f"{(rate * 100).normalize():f}%"


def money_text(amount: int) -> str:
    """VND with a dot as thousands separator, the Vietnamese way: 6000000 -> '6.000.000'."""
    return f"{amount:,}".replace(",", ".")


def estimate(total: int, rate: Decimal | None) -> int | None:
    """Tax on a revenue total at a flat rate, rounded half up once; None when the rule set has no rate."""
    return None if rate is None else round_half_up(Decimal(total) * rate)

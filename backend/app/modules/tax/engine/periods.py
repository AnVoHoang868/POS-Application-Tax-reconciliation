"""Ranh giới quý/năm giờ Việt Nam và hạn nộp (spec 3.3, R9, ADR 3.3)."""

import calendar
from datetime import UTC, date, datetime, time, timedelta, timezone

from app.modules.tax.engine.codes import PeriodType

VN_TZ = timezone(timedelta(hours=7))
QUARTERS_PER_YEAR = 4
MONTHS_PER_QUARTER = 3
SATURDAY = 5  # date.weekday(): Monday is 0
_NOTICE_DUE = (1, 31)
_SETTLEMENT_DUE = (3, 31)


# Kiểm tra quý nằm trong 1..4.
def check_quarter(quarter: int) -> None:
    if not 1 <= quarter <= QUARTERS_PER_YEAR:
        raise ValueError(f"quarter ngoài 1..4: {quarter}")


# Ngày thuộc quý nào (1..4).
def quarter_of(day: date) -> int:
    return (day.month - 1) // MONTHS_PER_QUARTER + 1


# Ngày đầu tiên của quý.
def quarter_first_day(year: int, quarter: int) -> date:
    check_quarter(quarter)
    return date(year, (quarter - 1) * MONTHS_PER_QUARTER + 1, 1)


# Ngày cuối cùng của quý.
def quarter_last_day(year: int, quarter: int) -> date:
    check_quarter(quarter)
    month = quarter * MONTHS_PER_QUARTER
    return date(year, month, calendar.monthrange(year, month)[1])


# Khoảng [đầu, cuối) của quý theo giờ Việt Nam, đổi sang UTC để truy vấn CSDL.
def quarter_range_utc(year: int, quarter: int) -> tuple[datetime, datetime]:
    """Khoảng [bắt đầu, kết thúc) của quý theo giờ VN, đổi sang UTC."""
    start = datetime.combine(quarter_first_day(year, quarter), time.min, VN_TZ)
    end = datetime.combine(quarter_last_day(year, quarter) + timedelta(days=1), time.min, VN_TZ)
    return start.astimezone(UTC), end.astimezone(UTC)


# Hạn rơi vào thứ Bảy hoặc Chủ nhật thì chuyển sang thứ Hai; chưa xử lý ngày lễ.
def _next_working_day(day: date) -> date:
    """A deadline that falls on a Saturday or Sunday moves to the following Monday (public holidays are not modelled:
    they change every year, so a holiday deadline is shown one or more days early, never late)."""
    while day.weekday() >= SATURDAY:
        day += timedelta(days=1)
    return day


# Hạn thông báo doanh thu nửa năm của hộ mới ra kinh doanh (Nghị định 68 Điều 9): 31/7 và 31/01 năm sau.
def half_year_due_date(year: int, half: int) -> date:
    """Hạn thông báo doanh thu của hộ mới ra kinh doanh (Nghị định 68 Điều 9 khoản 1): 6 tháng đầu năm chậm nhất 31/7,
    6 tháng cuối năm chậm nhất 31/01 năm sau. Hạn rơi vào cuối tuần thì chuyển sang thứ Hai kế tiếp."""
    if half == 1:
        return _next_working_day(date(year, 7, 31))
    return _next_working_day(date(year + 1, *_NOTICE_DUE))


# Hạn nộp theo loại kỳ: quý là cuối tháng đầu quý sau, thông báo năm 31/01, quyết toán 31/03 năm sau.
def due_date(year: int, period_type: PeriodType | str, period_no: int) -> date:
    """Hạn nộp: quý = cuối tháng đầu quý sau; thông báo 31/01; quyết toán 31/03 năm sau. Hạn rơi vào thứ Bảy hoặc
    Chủ nhật thì chuyển sang thứ Hai kế tiếp."""
    kind = PeriodType(period_type)
    if kind is PeriodType.ANNUAL_NOTICE:
        return _next_working_day(date(year + 1, *_NOTICE_DUE))
    if kind is PeriodType.ANNUAL_SETTLEMENT:
        return _next_working_day(date(year + 1, *_SETTLEMENT_DUE))
    next_quarter_start = quarter_last_day(year, period_no) + timedelta(days=1)
    last_day = calendar.monthrange(next_quarter_start.year, next_quarter_start.month)[1]
    return _next_working_day(next_quarter_start.replace(day=last_day))

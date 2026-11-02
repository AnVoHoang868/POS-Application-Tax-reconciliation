"""Quy tắc thuần của M6 Bảo hành và tra cứu serial (không chạm DB, không đọc đồng hồ: `now` được truyền vào).

Công thức theo m6-spec mục 4: tính theo NGÀY LỊCH giờ Việt Nam so với `warranty_end_date`, không theo 24 giờ trôi.
"""
from __future__ import annotations

import re
import unicodedata
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal
from enum import StrEnum
from typing import Optional

from app.core.errors import AppError, validation_error
from app.core.text import clean_text
from app.modules.customers.schemas import normalize_phone
from app.services.ledger import VN_TZ, vn_date

EXPIRING_DAYS = 30  # DC-M6-4: hằng số trong mã, chưa đưa vào cấu hình cửa hàng
MAX_QUERY_LENGTH = 100  # DC-M6-7
DEFAULT_LIMIT = 50
MAX_LIMIT = 200


class WarrantyStatus(StrEnum):
    ACTIVE = "ACTIVE"
    EXPIRING = "EXPIRING"
    EXPIRED = "EXPIRED"
    RETURNED = "RETURNED"
    NO_WARRANTY = "NO_WARRANTY"


class MatchType(StrEnum):
    SERIAL = "SERIAL"
    INVOICE_CODE = "INVOICE_CODE"
    PHONE = "PHONE"


# Ưu tiên khi một dòng khớp nhiều cách (BR-M6-12): số nhỏ hơn thắng
MATCH_PRIORITY = {MatchType.SERIAL: 1, MatchType.INVOICE_CODE: 2, MatchType.PHONE: 3}


def _vn_end_date(end: datetime) -> date:
    """
    Ngày lịch giờ VN của hạn bảo hành. Dữ liệu bẩn sát cận miền datetime (từ 9999-12-31T17:00Z, ngày VN đã là
    năm 10000; hoặc sát 0001-01-01) làm `astimezone` ném OverflowError: kẹp về date.max / date.min thay vì 500.
    """
    if end.tzinfo is None:
        # Nguồn gốc lỗi OBS-01: asyncpg trả datetime NAIVE (đã là UTC) cho timestamptz đúng cận miền
        # (datetime.max / datetime.min); astimezone trên naive coi là giờ máy nên ném ValueError (không phải Overflow).
        end = end.replace(tzinfo=timezone.utc)
    try:
        return end.astimezone(VN_TZ).date()
    except (OverflowError, ValueError):
        return date.max if end.year >= 9999 else date.min


def compute_status(*, quantity: Decimal, returned_quantity: Decimal, warranty_end_date: Optional[datetime],
                   now: datetime) -> tuple[WarrantyStatus, Optional[int]]:
    """
    Trạng thái bảo hành và số ngày còn lại (mục 4.2). Thứ tự xét, khớp đầu tiên thì dừng:
    RETURNED, NO_WARRANTY, ACTIVE (> 30 ngày), EXPIRING (0..30), EXPIRED (< 0).
    `days_remaining` là None với RETURNED và NO_WARRANTY.
    """
    if returned_quantity >= quantity:
        return WarrantyStatus.RETURNED, None
    if warranty_end_date is None:
        return WarrantyStatus.NO_WARRANTY, None
    days = (_vn_end_date(warranty_end_date) - vn_date(now)).days
    if days > EXPIRING_DAYS:
        return WarrantyStatus.ACTIVE, days
    if days >= 0:
        return WarrantyStatus.EXPIRING, days
    return WarrantyStatus.EXPIRED, days


def normalize_query(raw: Optional[str]) -> str:
    """
    Chuẩn hóa `q` (BR-M6-08): NFC, cắt khoảng trắng đầu cuối, 1..100 ký tự, không ký tự điều khiển / bidi / ẩn.
    Khoảng trắng bên trong giữ nguyên.
    """
    if raw is None:
        raise validation_error("q", "required")
    try:
        cleaned = clean_text(raw)
    except ValueError:
        raise validation_error("q", "contains control or invisible formatting characters")
    if cleaned is None:
        raise validation_error("q", "must not be empty")
    if len(cleaned) > MAX_QUERY_LENGTH:
        raise validation_error("q", f"must be at most {MAX_QUERY_LENGTH} characters")
    return cleaned


def serial_variants(query: str) -> list[str]:
    """
    Các dạng của `q` đem so với `lower(serial_number)`: dạng gốc, NFC (dạng chuẩn) và NFD (dữ liệu cũ nhập từ bộ
    gõ cho ra dạng tổ hợp). Việc hạ chữ thường làm ở PostgreSQL trên CẢ HAI phía (`lower(col) = lower(:q)`) để
    cùng một bộ quy tắc chữ hoa/thường với chỉ mục biểu thức. Vẫn là so khớp chính xác, không bỏ dấu tiếng Việt.
    """
    forms = {query, unicodedata.normalize("NFC", query), unicodedata.normalize("NFD", query)}
    return sorted(forms)


_PHONE_SEPARATORS = re.compile(r"[\s\-.()]")


def phone_from_query(query: str) -> Optional[str]:
    """Số điện thoại chuẩn hóa (0xxxxxxxxx) nếu `q` là SĐT hợp lệ, ngược lại None (BR-M6-10). Dùng hàm của M4."""
    try:
        return normalize_phone(_PHONE_SEPARATORS.sub("", query))
    except ValueError:
        return None


_DATE_RE = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}")


def parse_date_param(value: Optional[str], field: str) -> Optional[date]:
    """`YYYY-MM-DD` ngày lịch có thật, năm 0001..9999 (BR-M6-15). Không nhận giờ, timestamp, định dạng khác."""
    if value is None:
        return None
    if not _DATE_RE.fullmatch(value):
        raise validation_error(field, "must be YYYY-MM-DD")
    try:
        return date(int(value[0:4]), int(value[5:7]), int(value[8:10]))
    except ValueError:
        raise validation_error(field, "not a real calendar date")


def parse_status_param(value: Optional[str]) -> Optional[WarrantyStatus]:
    if value is None:
        return None
    try:
        return WarrantyStatus(value)  # chữ hoa, phân biệt; "", "active", "ALL", "A,B" đều sai
    except ValueError:
        raise validation_error("status", "must be one of " + ", ".join(s.value for s in WarrantyStatus))


def date_plus(day: date, days: int) -> Optional[date]:
    try:
        return day + timedelta(days=days)
    except OverflowError:
        return None

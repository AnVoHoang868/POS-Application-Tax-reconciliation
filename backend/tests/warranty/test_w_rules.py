"""M6: quy tắc thuần (không DB): công thức trạng thái, biên 00:00 giờ VN, chuẩn hóa q, SĐT, ngày."""
from datetime import date, datetime, timezone
from decimal import Decimal

import pytest

from app.core.errors import AppError
from app.modules.warranty.rules import (
    WarrantyStatus as S, compute_status, normalize_query, parse_date_param, parse_status_param, phone_from_query,
    serial_variants,
)
from app.core.pagination import decode_time_id_cursor as decode_cursor, encode_time_id_cursor as encode_cursor
from tests.warranty.w_helpers import end_of

ONE, ZERO = Decimal("1.000"), Decimal("0.000")
D = date(2026, 10, 30)


def utc(y, mo, d, h=0, mi=0, s=0):
    return datetime(y, mo, d, h, mi, s, tzinfo=timezone.utc)


def status_of(end, now, returned=ZERO, qty=ONE):
    return compute_status(quantity=qty, returned_quantity=returned, warranty_end_date=end, now=now)


NOW = utc(2026, 10, 30, 3)  # 10:00 ngày D giờ VN


# ------------------------------------------------------------------ AC-M6-24: giá trị biên 31/30/29/1/0/-1
@pytest.mark.parametrize("offset,status,days", [
    (31, S.ACTIVE, 31), (30, S.EXPIRING, 30), (29, S.EXPIRING, 29), (1, S.EXPIRING, 1), (0, S.EXPIRING, 0),
    (-1, S.EXPIRED, -1), (-3, S.EXPIRED, -3), (-30, S.EXPIRED, -30), (363, S.ACTIVE, 363), (32, S.ACTIVE, 32),
])
def test_boundary_days(offset, status, days):
    from datetime import timedelta
    assert status_of(end_of(D + timedelta(days=offset)), NOW) == (status, days)


# ------------------------------------------------------------------ AC-M6-25: ranh giới 00:00 giờ VN
def test_midnight_boundaries_end_today():
    end = end_of(D)  # D 23:59:59+07 = D 16:59:59Z
    assert end == utc(2026, 10, 30, 16, 59, 59)
    assert status_of(end, utc(2026, 10, 29, 17, 0, 0)) == (S.EXPIRING, 0)   # D 00:00:00 giờ VN
    assert status_of(end, utc(2026, 10, 29, 16, 59, 59)) == (S.EXPIRING, 1)  # D-1 23:59:59 giờ VN
    assert status_of(end, utc(2026, 10, 30, 16, 59, 59)) == (S.EXPIRING, 0)  # D 23:59:59 giờ VN
    assert status_of(end, utc(2026, 10, 30, 17, 0, 0)) == (S.EXPIRED, -1)    # D+1 00:00:00 giờ VN


def test_midnight_boundaries_end_in_30_and_31_days():
    from datetime import timedelta
    end30, end31 = end_of(D + timedelta(days=30)), end_of(D + timedelta(days=31))
    assert status_of(end30, utc(2026, 10, 29, 17, 0, 0)) == (S.EXPIRING, 30)
    assert status_of(end30, utc(2026, 10, 30, 16, 59, 59)) == (S.EXPIRING, 30)
    assert status_of(end30, utc(2026, 10, 30, 17, 0, 0)) == (S.EXPIRING, 29)
    assert status_of(end31, utc(2026, 10, 29, 17, 0, 0)) == (S.ACTIVE, 31)
    assert status_of(end31, utc(2026, 10, 30, 17, 0, 0)) == (S.EXPIRING, 30)


def test_status_uses_vn_calendar_day_not_utc_day_nor_24h():
    # 01:00 giờ VN ngày D (= D-1 18:00Z): ngày UTC vẫn là D-1, nhưng ngày VN là D
    assert status_of(end_of(D), utc(2026, 10, 29, 18, 0, 0)) == (S.EXPIRING, 0)
    # hạn D-1: lúc 00:00:01 giờ VN ngày D chưa tới 24 giờ sau hạn nhưng đã EXPIRED
    assert status_of(end_of(date(2026, 10, 29)), utc(2026, 10, 29, 17, 0, 1)) == (S.EXPIRED, -1)


# ------------------------------------------------------------------ thứ tự xét: RETURNED > NO_WARRANTY > ngày
def test_returned_beats_everything():
    assert status_of(end_of(date(2026, 9, 1)), NOW, returned=ONE) == (S.RETURNED, None)  # đã quá hạn
    assert status_of(end_of(date(2027, 9, 1)), NOW, returned=ONE) == (S.RETURNED, None)
    assert status_of(None, NOW, returned=ONE) == (S.RETURNED, None)  # cả không có hạn
    assert status_of(end_of(D), NOW, returned=Decimal("0.999"))[0] is S.EXPIRING


def test_no_warranty():
    assert status_of(None, NOW) == (S.NO_WARRANTY, None)


def test_status_is_a_pure_function_of_now():
    end = end_of(D)
    assert status_of(end, NOW) == status_of(end, NOW)
    assert status_of(end, utc(2026, 11, 5)) != status_of(end, NOW)


# ------------------------------------------------------------------ chuẩn hóa q (BR-M6-08)
def test_normalize_query_trims_and_keeps_inner_spaces():
    assert normalize_query("  SN-889922  ") == "SN-889922"
    assert normalize_query("SN 889922") == "SN 889922"
    assert normalize_query(" SN-1　") == "SN-1"  # khoảng trắng Unicode


@pytest.mark.parametrize("raw", [None, "", "   ", " ", "a" * 101, "  " + "a" * 101 + "  ",
                                 "a\x00b", "a\nb", "a\rb", "a\tb", "‮abc", "a​b", "﻿abc", "a\u0085b",
                                 "a\x7fb", "a⁦b", "a‏b"])
def test_normalize_query_rejects(raw):
    with pytest.raises(AppError) as err:
        normalize_query(raw)
    assert err.value.code == "VALIDATION_FAILED" and err.value.status_code == 400
    assert err.value.details["fields"][0]["field"] == "q"


def test_normalize_query_length_counts_after_trim():
    assert len(normalize_query("a" * 100)) == 100
    assert len(normalize_query("  " + "a" * 100 + "  ")) == 100


def test_serial_variants_are_raw_nfc_nfd_forms_and_never_strip_accents():
    import unicodedata
    assert serial_variants("SN-889922") == ["SN-889922"]
    forms = serial_variants("SN-Đức")
    assert "SN-Đức" in forms and unicodedata.normalize("NFD", "SN-Đức") in forms
    assert all(f.lower() != "sn-duc" for f in forms)  # không bỏ dấu
    assert len(serial_variants("e" + chr(0x301))) == 2  # NFD và NFC khác nhau thì cả hai


# ------------------------------------------------------------------ SĐT (BR-M6-10)
@pytest.mark.parametrize("raw", ["0912345678", "+84912345678", "84912345678", "+84 912 345 678", "0912.345.678",
                                 "0912-345-678", "(0912) 345 678"])
def test_phone_forms_normalize_to_the_same_number(raw):
    assert phone_from_query(raw) == "0912345678"


@pytest.mark.parametrize("raw", ["SN-889922", "123", "09123456", "0212345678", "84912", "abc", "%", "0912345678x",
                                 "+8491234567890"])
def test_non_phone_is_none(raw):
    assert phone_from_query(raw) is None


# ------------------------------------------------------------------ ngày (BR-M6-15)
@pytest.mark.parametrize("raw,expected", [("2026-10-30", date(2026, 10, 30)), ("0001-01-01", date(1, 1, 1)),
                                          ("9999-12-31", date(9999, 12, 31)), ("2024-02-29", date(2024, 2, 29)),
                                          (None, None)])
def test_parse_date_ok(raw, expected):
    assert parse_date_param(raw, "from") == expected


@pytest.mark.parametrize("raw", ["2026-02-30", "2026-13-01", "2026-00-10", "2026-1-5", "30/10/2026", "20261030",
                                 "2026-10-30T00:00:00", "0000-01-01", "10000-01-01", "-2026-10-30", "abc", "",
                                 "2025-02-29", "٢٠٢٦-١٠-٣٠", " 2026-10-30", "2026-10-30\n"])
def test_parse_date_rejects(raw):
    with pytest.raises(AppError) as err:
        parse_date_param(raw, "to")
    assert err.value.code == "VALIDATION_FAILED" and err.value.details["fields"][0]["field"] == "to"


@pytest.mark.parametrize("raw", ["active", "ALL", "", "EXPIRING,EXPIRED", "Active", " ACTIVE", "RETURN"])
def test_parse_status_rejects(raw):
    with pytest.raises(AppError) as err:
        parse_status_param(raw)
    assert err.value.details["fields"][0]["field"] == "status"


@pytest.mark.parametrize("name", ["ACTIVE", "EXPIRING", "EXPIRED", "RETURNED", "NO_WARRANTY"])
def test_parse_status_ok(name):
    assert parse_status_param(name).value == name
    assert parse_status_param(None) is None


# ------------------------------------------------------------------ cursor
def test_cursor_roundtrip_and_garbage():
    import uuid
    moment, rid = utc(2026, 10, 28, 7, 0, 0), uuid.uuid4()
    assert decode_cursor(encode_cursor(moment, rid)) == (moment, rid)
    assert decode_cursor(None) is None
    from app.core.pagination import encode_keyset
    for bad in ["abc", "!!!", "a" * 10_000, encode_keyset({"t": "x", "i": "y"}), encode_keyset({"t": "2026-01-01"}),
                encode_keyset({"t": "2026-10-28T07:00:00", "i": str(rid)}),  # không múi giờ
                encode_keyset({"t": "9999-12-31T23:59:59-23:00", "i": str(rid)}),  # tràn khi đổi UTC
                encode_keyset({"t": "2026-10-28T07:00:00+00:00", "i": 5}), "e30="]:
        with pytest.raises(AppError) as err:
            decode_cursor(bad)
        assert err.value.status_code == 400 and err.value.details["fields"][0]["field"] == "cursor"

"""QA M6: khoảng trống do QA tìm thấy sau khi đo độ phủ (không sửa mã/test cũ). Kỳ vọng lấy từ m6-spec.

- compute_status: MC/DC cho điều kiện RETURNED / NO_WARRANTY, giá trị biên ở cận miền datetime.
- _status_conditions: nhánh `date_plus` tràn (hôm nay sát 9999-12-31), BR-M6-15.
- Tìm theo serial NFD/NFC, tìm theo SĐT bị bỏ dấu phân cách, thứ tự đồng hạng, cursor ở cận miền.
"""
import unicodedata
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal

import pytest

from app.core.errors import AppError
from app.core.pagination import decode_time_id_cursor, encode_keyset
from app.modules.warranty import service as svc
from app.modules.warranty.rules import (
    WarrantyStatus as S, compute_status, date_plus, normalize_query, parse_date_param, phone_from_query,
)
from tests.warranty.w_helpers import SEARCH, Shop, at_vn, end_of, freeze, uid, API

ONE, ZERO = Decimal("1.000"), Decimal("0.000")
NOW = datetime(2026, 10, 30, 3, 0, 0, tzinfo=timezone.utc)


# ---------------------------------------------------------------- MC/DC compute_status (không DB)
@pytest.mark.parametrize("returned,end,expect", [
    (ONE, end_of(date(2026, 12, 31)), S.RETURNED),     # returned >= quantity đổi kết quả (end có giá trị)
    (ONE, None, S.RETURNED),                          # RETURNED thắng NO_WARRANTY
    (ZERO, None, S.NO_WARRANTY),                      # end rỗng đổi kết quả
    (ZERO, end_of(date(2026, 12, 31)), S.ACTIVE),
    (Decimal("0.999"), None, S.NO_WARRANTY),          # trả một phần chưa phải RETURNED
    (Decimal("1.001"), end_of(date(2026, 12, 31)), S.RETURNED),  # trả vượt vẫn RETURNED
])
def test_m6_br_06_07_status_mcdc(returned, end, expect):
    st, days = compute_status(quantity=ONE, returned_quantity=returned, warranty_end_date=end, now=NOW)
    assert st == expect
    assert (days is None) == (expect in (S.RETURNED, S.NO_WARRANTY))


def test_m6_br_04_status_naive_vs_aware_end_uses_calendar_day_not_24h():
    # còn 23 tiếng nhưng sang ngày lịch khác: tính theo NGÀY, không theo 24 giờ trôi (mục 4.4)
    end = end_of(date(2026, 10, 31))
    now = datetime(2026, 10, 30, 16, 59, 59, tzinfo=timezone.utc)  # 23:59:59 giờ VN ngày D
    assert compute_status(quantity=ONE, returned_quantity=ZERO, warranty_end_date=end, now=now) == (S.EXPIRING, 1)
    now2 = now + timedelta(seconds=1)  # 00:00:00 ngày D+1
    assert compute_status(quantity=ONE, returned_quantity=ZERO, warranty_end_date=end, now=now2) == (S.EXPIRING, 0)


def test_m6_br_04_status_extreme_end_does_not_crash():
    """warranty_end_date sát cận miền datetime (dữ liệu bẩn): không được 500 (bài học M9-BUG-01)."""
    for end in (datetime.max.replace(tzinfo=timezone.utc), datetime.min.replace(tzinfo=timezone.utc) + timedelta(days=1)):
        compute_status(quantity=ONE, returned_quantity=ZERO, warranty_end_date=end, now=NOW)


# ---------------------------------------------------------------- date_plus / _status_conditions ở cận ngày
def test_m6_br_15_date_plus_overflow_returns_none():
    assert date_plus(date(9999, 12, 31), 1) is None
    assert date_plus(date(9999, 12, 1), 31) is None
    assert date_plus(date(2026, 10, 30), 31) == date(2026, 11, 30)


@pytest.mark.parametrize("status", [S.ACTIVE, S.EXPIRING, S.EXPIRED, S.NO_WARRANTY, S.RETURNED])
@pytest.mark.parametrize("today", [date(9999, 12, 31), date(9999, 12, 20), date(1, 1, 1), date(2028, 2, 29)])
def test_m6_br_15_status_conditions_never_raise(status, today):
    conds = svc._status_conditions(status, today)
    assert isinstance(conds, list) and conds


def test_m6_br_05_status_conditions_active_empty_when_plus31_overflows():
    # hôm nay 9999-12-31: không còn ngày D+31 nên không máy nào ACTIVE; EXPIRING không có cận trên
    sql_active = str(svc._status_conditions(S.ACTIVE, date(9999, 12, 31))[-1])
    assert "false" in sql_active.lower()
    assert len(svc._status_conditions(S.EXPIRING, date(9999, 12, 31))) == 2
    assert len(svc._status_conditions(S.EXPIRING, date(2026, 10, 30))) == 3


@pytest.mark.parametrize("raw,ok", [("2026-10-30", True), ("0001-01-01", True), ("9999-12-31", True), ("2028-02-29", True),
                                    ("2026-02-29", False), ("2100-02-29", False), ("0000-01-01", False), ("10000-01-01", False),
                                    ("2026-10-30\n", False), ("٢٠٢٦-10-30", False), ("2026-10-3", False)])
def test_m6_br_15_parse_date_param_boundaries(raw, ok):
    if ok:
        assert parse_date_param(raw, "from").isoformat() == raw
    else:
        with pytest.raises(AppError) as e:
            parse_date_param(raw, "from")
        assert e.value.status_code == 400


# ---------------------------------------------------------------- cursor (core/pagination phần mới)
@pytest.mark.parametrize("payload", [
    {"t": "0001-01-01T00:00:00+07:00", "i": uid()},    # tràn khi đổi UTC
    {"t": "9999-12-31T23:59:59-07:00", "i": uid()},    # tràn phía trên
    {"t": "2026-01-01T00:00:00", "i": uid()},          # thiếu múi giờ
    {"t": "2026-01-01T00:00:00+00:00", "i": "not-uuid"},
    {"t": "zzz", "i": uid()},
    {"t": "2026-01-01T00:00:00+00:00"},                # thiếu khóa i
    {"t": 5, "i": uid()},                              # sai kiểu
])
def test_m6_br_14_cursor_malformed_is_400(payload):
    with pytest.raises(AppError) as e:
        decode_time_id_cursor(encode_keyset(payload))
    assert e.value.status_code == 400 and e.value.details["fields"][0]["field"] == "cursor"


def test_m6_br_14_cursor_none_and_roundtrip():
    assert decode_time_id_cursor(None) is None and decode_time_id_cursor("") is None
    moment = datetime(2026, 10, 30, 3, 0, 0, 123456, tzinfo=timezone.utc)
    i = uid()
    t, got = decode_time_id_cursor(svc.encode_time_id_cursor(moment, i))
    assert t == moment and str(got) == i


# ---------------------------------------------------------------- chuẩn hóa q / SĐT
@pytest.mark.parametrize("raw", ["a b", "a b", "a­b", "a⁠b", "a᠎b", "a️b"])
def test_m6_br_08_odd_invisible_chars_do_not_500(raw):
    """Ký tự ẩn lạ (U+2028/2029 ngắt dòng, soft hyphen, word joiner...): hoặc 400 hoặc chấp nhận, không ngoại lệ lạ."""
    try:
        normalize_query(raw)
    except AppError as e:
        assert e.status_code == 400


@pytest.mark.parametrize("raw,expected", [
    ("0912345678", "0912345678"), ("+84912345678", "0912345678"), ("84912345678", "0912345678"),
    ("+84 912 345 678", "0912345678"), ("0912.345.678", "0912345678"), ("(0912) 345-678", "0912345678"),
    ("0912 345 678", "0912345678"), ("091234567", None), ("09123456789", None), ("", None), ("abc", None),
])
def test_m6_br_10_phone_variants(raw, expected):
    assert phone_from_query(raw) == expected


# ---------------------------------------------------------------- DB: NFD/NFC, hạng và hóa đơn đồng thời
pytestmark_db = pytest.mark.asyncio


@pytest.mark.asyncio
async def test_m6_br_09_serial_nfd_query_matches_nfc_stored_and_reverse(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product("Máy NFC")
    nfc = unicodedata.normalize("NFC", "SN-Đức-é")
    nfd = unicodedata.normalize("NFD", nfc)
    await shop.device(nfc, p)
    for q in (nfc, nfd, nfc.lower(), nfd.upper()):
        res = await shop.get(SEARCH, q=q)
        assert res.status_code == 200 and res.json()["total"] == 1, q
    # NFD lưu sẵn (dữ liệu cũ), tìm bằng NFC
    shop2 = await Shop.create(client, roles=False)
    p2 = await shop2.product("Máy NFD")
    await shop2.device(nfd, p2)
    for q in (nfc, nfd):
        res = await shop2.get(SEARCH, q=q)
        assert res.status_code == 200 and res.json()["total"] == 1, q
    # không bỏ dấu
    assert (await shop2.get(SEARCH, q="SN-Duc-e")).json()["total"] == 0


@pytest.mark.asyncio
async def test_m6_br_12_same_instant_tie_break_by_detail_id_desc_across_pages(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product("Máy đồng hạng")
    sold = at_vn(date(2026, 10, 20), 9)
    lines = [{"product_id": p["id"], "serial": f"TIE-{i}", "warranty_days": 365} for i in range(5)]
    inv = await shop.invoice(lines, sold_at=sold, code="HD-TIE-1")
    got, cur = [], None
    while True:
        params = {"q": "HD-TIE-1", "limit": 2}
        if cur:
            params["cursor"] = cur
        res = await shop.get(SEARCH, **params)
        assert res.status_code == 200, res.text
        got += [i["invoice_detail_id"] for i in res.json()["items"]]
        cur = res.json()["next_cursor"]
        if not cur:
            break
    assert got == sorted(inv["details"].values(), reverse=True) and len(set(got)) == 5


@pytest.mark.asyncio
async def test_m6_br_13_list_filters_combined_status_and_dates(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product("Máy lọc kết hợp")
    a = await shop.device("CF-A", p, sold_at=at_vn(date(2026, 10, 1), 10), end=end_of(date(2026, 11, 15)))   # EXPIRING (16)
    b = await shop.device("CF-B", p, sold_at=at_vn(date(2026, 10, 10), 10), end=end_of(date(2026, 11, 15)))  # EXPIRING
    c = await shop.device("CF-C", p, sold_at=at_vn(date(2026, 10, 10), 10), end=end_of(date(2027, 11, 15)))  # ACTIVE
    res = await shop.get(API, status="EXPIRING", **{"from": "2026-10-05", "to": "2026-10-31"})
    assert [i["invoice_detail_id"] for i in res.json()["items"]] == [b["id"]] and res.json()["total"] == 1
    res = await shop.get(API, status="EXPIRING")
    assert {i["invoice_detail_id"] for i in res.json()["items"]} == {a["id"], b["id"]}
    res = await shop.get(API, status="ACTIVE", **{"from": "2026-10-10", "to": "2026-10-10"})
    assert [i["invoice_detail_id"] for i in res.json()["items"]] == [c["id"]]


@pytest.mark.asyncio
async def test_m6_br_16_deleted_customer_phone_not_in_response_text_even_via_name(client, monkeypatch):
    """SĐT khách xóa mềm không lộ ở bất kỳ chỗ nào của body, kể cả khi tên khách chính là chuỗi SĐT khác."""
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product("Máy khách xóa")
    cus = await shop.customer("Khách Xóa", phone="0911222333")
    d = await shop.device("DEL-QA-1", p, customer_id=cus["id"])
    res = await client.delete(f"/api/v1/customers/{cus['id']}", headers=shop.admin)
    assert res.status_code in (200, 204)
    for path, params in ((f"{API}/{d['id']}", None), (SEARCH, {"q": "DEL-QA-1"}), (API, None)):
        r = await shop.get(path, **(params or {}))
        assert r.status_code == 200 and "0911222333" not in r.text and "911222333" not in r.text
        body = r.json()
        item = body if "customer" in body else body["items"][0]
        assert item["customer"] == {"id": cus["id"], "name": "Khách Xóa", "phone": None, "is_deleted": True}

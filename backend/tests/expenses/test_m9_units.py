"""M9 test đơn vị thuần (không DB): giờ truyền vào, chuẩn hóa, băm, cursor."""
import uuid
from datetime import date, timedelta

import pytest

from app.core.errors import AppError
from app.core.pagination import decode_keyset, encode_keyset
from app.modules.expenses.common import day_after_start_utc, vn_date, vn_day_start_utc
from app.modules.expenses.schemas import ExpenseCreateRequest, normalize_text
from app.modules.expenses.service import compute_request_hash, expense_time_bounds
from tests.expenses.m9_helpers import utc


def _req(**kw) -> ExpenseCreateRequest:
    base = {"id": uuid.uuid4(), "category_id": uuid.uuid4(), "account_id": uuid.uuid4(), "amount": 5}
    return ExpenseCreateRequest(**{**base, **kw})


def test_vn_day_helpers_use_utc_plus_7():
    assert vn_date(utc(2026, 10, 28, 16, 59, 59)) == date(2026, 10, 28)
    assert vn_date(utc(2026, 10, 28, 17, 0, 0)) == date(2026, 10, 29)
    assert vn_day_start_utc(date(2026, 10, 1)) == utc(2026, 9, 30, 17)
    assert day_after_start_utc(date(2026, 10, 31)) == utc(2026, 10, 31, 17)
    assert day_after_start_utc(date(2026, 12, 31)) == utc(2026, 12, 31, 17)


def test_expense_time_bounds_30_calendar_days_vn():
    assert expense_time_bounds(utc(2026, 10, 28, 16, 59, 59)) == (utc(2026, 9, 27, 17), utc(2026, 10, 28, 16, 59, 59))
    assert expense_time_bounds(utc(2026, 10, 28, 17, 0, 0))[0] == utc(2026, 9, 28, 17)
    # qua tháng và năm nhuận: 1/3/2028 VN - 30 ngày = 31/1/2028
    assert expense_time_bounds(utc(2028, 3, 1, 5))[0] == utc(2028, 1, 30, 17)
    earliest, latest = expense_time_bounds(utc(2026, 1, 15, 3))
    assert latest - earliest > timedelta(days=30)


def test_normalize_text_nfc_strip_and_empty_to_none():
    import unicodedata
    assert normalize_text("  a  ") == "a" and normalize_text("   ") is None and normalize_text(None) is None
    assert normalize_text(unicodedata.normalize("NFD", "Điện")) == "Điện"


def test_request_hash_is_stable_and_ignores_id_and_formatting():
    base = _req(recipient_name="  EVN  ", description="")
    same_but_id = _req(id=uuid.uuid4(), category_id=base.category_id, account_id=base.account_id,
                       recipient_name="EVN", description=None)
    assert compute_request_hash(base) == compute_request_hash(same_but_id)
    assert compute_request_hash(base) != compute_request_hash(
        _req(category_id=base.category_id, account_id=base.account_id, recipient_name="EVN", amount=6))
    with_time = _req(category_id=base.category_id, account_id=base.account_id, recipient_name="EVN",
                     expense_time="2026-10-28T10:00:00+07:00")
    assert compute_request_hash(with_time) != compute_request_hash(same_but_id)
    other_tz = _req(category_id=base.category_id, account_id=base.account_id, recipient_name="EVN",
                    expense_time="2026-10-28T03:00:00Z")
    assert compute_request_hash(with_time) == compute_request_hash(other_tz)  # cùng thời điểm UTC


def test_keyset_cursor_round_trip_and_rejects_garbage():
    token = encode_keyset({"t": "2026-10-28T07:00:00.123456+00:00", "i": "abc"})
    assert decode_keyset(token, ("t", "i")) == {"t": "2026-10-28T07:00:00.123456+00:00", "i": "abc"}
    assert decode_keyset(None, ("t", "i")) is None and decode_keyset("", ("t", "i")) is None
    for bad in ("garbage!", encode_keyset({"t": "x"}), encode_keyset({"t": 1, "i": 2})):
        with pytest.raises(AppError) as err:
            decode_keyset(bad, ("t", "i"))
        assert err.value.code == "VALIDATION_FAILED" and err.value.status_code == 400

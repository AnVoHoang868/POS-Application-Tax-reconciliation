"""M6-OBS-01: warranty_end_date sát cận miền datetime (dữ liệu bẩn) không bao giờ gây 500 ở list, search, detail."""
import uuid
from datetime import datetime, timezone

import pytest

from tests.helpers import db_execute
from tests.warranty.w_helpers import API, SEARCH, Shop, freeze

pytestmark = pytest.mark.asyncio


@pytest.mark.parametrize("end,status", [
    (datetime(9999, 12, 31, 23, 59, 59, tzinfo=timezone.utc), "ACTIVE"),
    (datetime(9999, 12, 31, 16, 59, 59, tzinfo=timezone.utc), "ACTIVE"),
    (datetime(9999, 12, 31, 17, 0, 0, tzinfo=timezone.utc), "ACTIVE"),
    (datetime(1, 1, 1, 1, 0, 0, tzinfo=timezone.utc), "EXPIRED"),
    # OBS-01: asyncpg trả datetime NAIVE ở đúng hai cận này; trước đây astimezone ném ValueError -> 500
    (datetime.max.replace(tzinfo=timezone.utc), "ACTIVE"),
    (datetime.min.replace(tzinfo=timezone.utc), "EXPIRED"),
])
async def test_extreme_warranty_end_never_500(client, monkeypatch, end, status):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    d = await shop.device("EXT-1", await shop.product())
    await db_execute("UPDATE invoice_details SET warranty_end_date = :e WHERE id = :i", e=end, i=uuid.UUID(d["id"]))
    one = await shop.get(f"{API}/{d['id']}")
    assert one.status_code == 200 and one.json()["status"] == status
    assert isinstance(one.json()["days_remaining"], int)
    assert (await shop.get(SEARCH, q="EXT-1")).json()["items"][0]["status"] == status
    for st in ("ACTIVE", "EXPIRING", "EXPIRED", "RETURNED", "NO_WARRANTY", None):
        params = {"status": st} if st else {}
        res = await shop.get(API, **params)
        assert res.status_code == 200, (st, res.text)
        assert (d["id"] in [i["invoice_detail_id"] for i in res.json()["items"]]) == (st in (None, status))
    for p in ({"from": "0001-01-01", "to": "9999-12-31"}, {"from": "9999-12-31"}, {"to": "0001-01-01"}):
        assert (await shop.get(API, **p)).status_code == 200


def test_naive_datetime_bounds_are_clamped_and_serialized():
    """Đơn vị: datetime naive ở hai cận (dạng asyncpg trả) không ném ValueError ở quy tắc lẫn serializer."""
    from datetime import date
    from app.core.serializers import utc_z
    from app.modules.warranty.rules import _vn_end_date
    assert _vn_end_date(datetime.max) == date.max
    assert _vn_end_date(datetime.min) == date.min
    assert _vn_end_date(datetime.max.replace(tzinfo=timezone.utc)) == date.max
    assert utc_z(datetime.max) == "9999-12-31T23:59:59.999999Z"
    assert utc_z(datetime.min) == "0001-01-01T00:00:00Z"

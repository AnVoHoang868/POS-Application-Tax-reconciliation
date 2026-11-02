"""M6 GET /warranty: danh sách theo trạng thái, lọc ngày bán, phân trang (UC-M6-02; AC-M6-17, 20..38)."""
import uuid
from datetime import date, timedelta

import pytest

from tests.helpers import db_execute
from tests.warranty.w_helpers import (
    API, CUSTOMER_KEYS, ITEM_KEYS, NOW, TODAY, Shop, at_vn, bulk_devices, end_of, freeze, uid,
)

pytestmark = pytest.mark.asyncio
STATUSES = ("ACTIVE", "EXPIRING", "EXPIRED", "RETURNED", "NO_WARRANTY")


def ids(res):
    assert res.status_code == 200, res.text
    return [i["invoice_detail_id"] for i in res.json()["items"]]


async def seven_devices(shop, product):
    """AC-M6-24: bảy máy với hạn D+31, D+30, D+29, D+1, D, D-1, D-30."""
    out = {}
    for offset in (31, 30, 29, 1, 0, -1, -30):
        d = await shop.device(f"B{offset}", product, end=end_of(TODAY + timedelta(days=offset)))
        out[offset] = d["id"]
    return out


# ------------------------------------------------------------------ AC-M6-24
async def test_boundary_days_each_device_in_exactly_one_tab(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    dev = await seven_devices(shop, p)
    expected = {"ACTIVE": [31], "EXPIRING": [30, 29, 1, 0], "EXPIRED": [-1, -30]}
    for status, offsets in expected.items():
        res = await shop.get(API, status=status)
        assert sorted(ids(res)) == sorted(dev[o] for o in offsets), status
        assert res.json()["total"] == len(offsets)
        for it in res.json()["items"]:
            assert it["status"] == status
            assert it["days_remaining"] == int(it["serial"][1:])
    for offset, did in dev.items():  # chi tiết khớp danh sách
        it = (await shop.get(f"{API}/{did}")).json()
        assert it["days_remaining"] == offset
        assert it["status"] == ("ACTIVE" if offset > 30 else "EXPIRING" if offset >= 0 else "EXPIRED")


async def test_tab_filter_agrees_with_formula_across_midnight(client, monkeypatch):
    """Ranh giới 00:00 giờ VN ở bộ lọc SQL: cùng dữ liệu, ba thời điểm gần nửa đêm."""
    from datetime import datetime, timezone
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    dev = await seven_devices(shop, p)
    for now, today in (
        (datetime(2026, 10, 29, 17, 0, 0, tzinfo=timezone.utc), date(2026, 10, 30)),   # 00:00:00 ngày D
        (datetime(2026, 10, 30, 16, 59, 59, tzinfo=timezone.utc), date(2026, 10, 30)),  # 23:59:59 ngày D
        (datetime(2026, 10, 30, 17, 0, 0, tzinfo=timezone.utc), date(2026, 10, 31)),   # 00:00:00 ngày D+1
        (datetime(2026, 10, 31, 16, 59, 59, tzinfo=timezone.utc), date(2026, 10, 31)),
    ):
        freeze(monkeypatch, now)
        for status in ("ACTIVE", "EXPIRING", "EXPIRED"):
            got = ids(await shop.get(API, status=status))
            for offset, did in dev.items():
                days = (end_of(TODAY + timedelta(days=offset)).astimezone(
                    __import__("app.services.ledger", fromlist=["VN_TZ"]).VN_TZ).date() - today).days
                want = "ACTIVE" if days > 30 else "EXPIRING" if days >= 0 else "EXPIRED"
                assert (did in got) == (want == status), (now, status, offset)


async def test_midnight_flips_tab_and_detail_consistently(client, monkeypatch):
    from datetime import datetime, timezone
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    d = await shop.device("MID-1", p, end=end_of(TODAY))
    freeze(monkeypatch, datetime(2026, 10, 30, 16, 59, 59, tzinfo=timezone.utc))
    assert ids(await shop.get(API, status="EXPIRING")) == [d["id"]]
    assert (await shop.get(f"{API}/{d['id']}")).json()["days_remaining"] == 0
    freeze(monkeypatch, datetime(2026, 10, 30, 17, 0, 0, tzinfo=timezone.utc))
    assert ids(await shop.get(API, status="EXPIRING")) == []
    assert ids(await shop.get(API, status="EXPIRED")) == [d["id"]]
    assert (await shop.get(f"{API}/{d['id']}")).json()["status"] == "EXPIRED"


async def test_examples_from_spec_4_5(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    sold = at_vn(date(2026, 10, 28), 14)
    a = await shop.device("EX-365", p, sold_at=sold, days=365)
    b = await shop.device("EX-20", p, sold_at=sold, days=20)
    c = await shop.device("EX-1", p, sold_at=sold, days=1)
    got = {k: (await shop.get(f"{API}/{v['id']}")).json() for k, v in (("a", a), ("b", b), ("c", c))}
    assert (got["a"]["status"], got["a"]["days_remaining"]) == ("ACTIVE", 363)
    assert got["a"]["warranty_end_date"] == "2027-10-28T16:59:59Z"
    assert (got["b"]["status"], got["b"]["days_remaining"]) == ("EXPIRING", 18)
    assert (got["c"]["status"], got["c"]["days_remaining"]) == ("EXPIRED", -1)


# ------------------------------------------------------------------ AC-M6-20, 21, 26, 27, 28
async def test_five_statuses_unfiltered_list_and_each_filter(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    d = {
        "ACTIVE": await shop.device("S-ACT", p, sold_at=at_vn(date(2026, 10, 1))),
        "EXPIRING": await shop.device("S-EXP", p, sold_at=at_vn(date(2026, 10, 2)), end=end_of(TODAY + timedelta(days=20))),
        "EXPIRED": await shop.device("S-OLD", p, sold_at=at_vn(date(2026, 10, 3)), end=end_of(TODAY - timedelta(days=3))),
        "RETURNED": await shop.device("S-RET", p, sold_at=at_vn(date(2026, 10, 4)), returned=1),
        "NO_WARRANTY": await shop.device("S-NONE", p, sold_at=at_vn(date(2026, 10, 5)), days=0),
    }
    allres = await shop.get(API)
    assert ids(allres) == [d[k]["id"] for k in ("NO_WARRANTY", "RETURNED", "EXPIRED", "EXPIRING", "ACTIVE")]
    assert allres.json()["total"] == 5
    for status in STATUSES:
        res = await shop.get(API, status=status)
        assert ids(res) == [d[status]["id"]], status
        assert res.json()["items"][0]["status"] == status
    # AC-M6-27: đã quá hạn rồi mới trả, và trả khi còn hạn: đều RETURNED
    over = await shop.device("S-OVER-RET", p, end=end_of(TODAY - timedelta(days=10)), returned=1)
    assert (await shop.get(f"{API}/{over['id']}")).json()["status"] == "RETURNED"
    assert over["id"] not in ids(await shop.get(API, status="EXPIRED"))
    assert over["id"] in ids(await shop.get(API, status="RETURNED"))
    for status in ("ACTIVE", "EXPIRING", "EXPIRED"):
        assert d["RETURNED"]["id"] not in ids(await shop.get(API, status=status))
        assert d["NO_WARRANTY"]["id"] not in ids(await shop.get(API, status=status))


async def test_returned_and_no_warranty_fields(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product(), await shop.customer("KH", "0912345678")
    ret = await shop.device("R-1", p, returned=1, customer_id=k["id"], code="HD-R-1")
    non = await shop.device("N-1", p, days=0, customer_id=k["id"], code="HD-N-1")
    r = (await shop.get(f"{API}/{ret['id']}")).json()
    assert (r["status"], r["days_remaining"], r["returned_quantity"]) == ("RETURNED", None, "1.000")
    n = (await shop.get(f"{API}/{non['id']}")).json()
    assert (n["status"], n["days_remaining"], n["warranty_days"]) == ("NO_WARRANTY", None, 0)
    assert n["warranty_end_date"] is None and n["warranty_start_date"] is None
    from tests.warranty.w_helpers import SEARCH
    for q in ("N-1", "0912345678", "HD-N-1"):  # tìm thấy bằng mọi cách
        found = (await shop.get(SEARCH, q=q)).json()["items"]
        assert non["id"] in [i["invoice_detail_id"] for i in found] and "NO_WARRANTY" in {i["status"] for i in found}


# ------------------------------------------------------------------ AC-M6-30
@pytest.mark.parametrize("status", ["active", "ALL", "", "EXPIRING,EXPIRED", "Active", "RETURN"])
async def test_status_filter_invalid_is_400(client, status):
    shop = await Shop.create(client, roles=False)
    res = await shop.get(API, status=status)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert res.json()["details"]["fields"][0]["field"] == "status"


# ------------------------------------------------------------------ AC-M6-31: lọc theo ngày bán
async def test_sold_date_filter_vn_midnight_boundaries(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    m1 = await shop.device("M1", p, sold_at=at_vn(date(2026, 10, 28), 23, 59, 59))   # 16:59:59Z
    m2 = await shop.device("M2", p, sold_at=at_vn(date(2026, 10, 29), 0, 0, 0))      # 17:00:00Z
    cases = [({"from": "2026-10-29"}, [m2]), ({"to": "2026-10-28"}, [m1]),
             ({"from": "2026-10-28", "to": "2026-10-28"}, [m1]), ({"from": "2026-10-29", "to": "2026-10-29"}, [m2]),
             ({"from": "2026-10-28", "to": "2026-10-29"}, [m2, m1]), ({"from": "2026-10-30"}, []),
             ({"to": "2026-10-27"}, [])]
    for params, want in cases:
        res = await shop.get(API, **params)
        assert ids(res) == [w["id"] for w in want], params
        assert res.json()["total"] == len(want)


async def test_date_range_combines_with_status(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    a = await shop.device("A", p, sold_at=at_vn(date(2026, 10, 20)))
    await shop.device("B", p, sold_at=at_vn(date(2026, 10, 25)), returned=1)
    assert ids(await shop.get(API, status="ACTIVE", **{"from": "2026-10-20", "to": "2026-10-26"})) == [a["id"]]


# ------------------------------------------------------------------ AC-M6-32, 33
async def test_from_after_to_is_400_equal_is_ok(client):
    shop = await Shop.create(client, roles=False)
    res = await shop.get(API, **{"from": "2026-10-30", "to": "2026-10-29"})
    assert res.status_code == 400 and res.json()["details"]["fields"][0]["field"] == "to"
    assert (await shop.get(API, **{"from": "2026-10-30", "to": "2026-10-30"})).status_code == 200


async def test_extreme_dates_are_200_never_500(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    d = await shop.device("X-1", p)
    full = await shop.get(API, **{"from": "0001-01-01", "to": "9999-12-31"})
    assert ids(full) == [d["id"]]
    assert ids(await shop.get(API, **{"from": "0001-01-01"})) == [d["id"]]
    assert ids(await shop.get(API, **{"to": "9999-12-31"})) == [d["id"]]
    for params in ({"from": "9999-12-31"}, {"to": "0001-01-01"}, {"from": "9999-12-31", "to": "9999-12-31"},
                   {"from": "0001-01-01", "to": "0001-01-01"}, {"from": "9999-12-30", "to": "9999-12-31"}):
        assert ids(await shop.get(API, **params)) == [], params
        assert (await shop.get(API, status="ACTIVE", **params)).status_code == 200


@pytest.mark.parametrize("bad", ["2026-02-30", "2026-13-01", "2026-00-10", "2026-1-5", "30/10/2026", "20261030",
                                 "2026-10-30T00:00:00", "0000-01-01", "10000-01-01", "-2026-10-30", "abc", "",
                                 "2026-10-30 ", "1e3"])
@pytest.mark.parametrize("name", ["from", "to"])
async def test_bad_dates_are_400(client, bad, name):
    shop = await Shop.create(client, roles=False)
    res = await shop.get(API, **{name: bad})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert res.json()["details"]["fields"][0]["field"] == name


# ------------------------------------------------------------------ AC-M6-34, 35, 36, 37
async def test_list_pagination_120_rows_defaults_and_order(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    await bulk_devices(shop, p, 120, start=NOW - timedelta(days=1), per_tick=4)  # nhiều dòng đồng hạng thời gian
    pages, cursor = [], None
    while True:
        res = await shop.get(API, **({"cursor": cursor} if cursor else {}))
        body = res.json()
        assert body["total"] == 120
        pages.append(body["items"])
        cursor = body["next_cursor"]
        if cursor is None:
            break
    assert [len(x) for x in pages] == [50, 50, 20]
    flat = [(i["sold_at"], i["invoice_detail_id"]) for page in pages for i in page]
    assert len({i for _, i in flat}) == 120
    assert flat == sorted(flat, reverse=True)
    # limit nhỏ nhất vẫn đi hết, không lặp
    seen, cursor = [], None
    for _ in range(130):
        body = (await shop.get(API, limit=1, **({"cursor": cursor} if cursor else {}))).json()
        seen += ids_of(body)
        cursor = body["next_cursor"]
        if cursor is None:
            break
    assert seen == [i for _, i in flat]


def ids_of(body):
    return [i["invoice_detail_id"] for i in body["items"]]


async def test_limit_200_returns_up_to_200_rows(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    await bulk_devices(shop, await shop.product(), 205, start=NOW - timedelta(days=1))
    body = (await shop.get(API, limit=200)).json()
    assert len(body["items"]) == 200 and body["next_cursor"] and body["total"] == 205
    assert len((await shop.get(API, limit=1)).json()["items"]) == 1


@pytest.mark.parametrize("limit", ["0", "201", "-1", "abc", "1.5", "", "9999999999999999999"])
async def test_limit_out_of_domain_is_400_not_clamped(client, limit):
    shop = await Shop.create(client, roles=False)
    res = await shop.get(API, limit=limit)
    assert res.status_code == 400 and res.json()["details"]["fields"][0]["field"] == "limit"


async def test_cursor_garbage_is_400_never_500(client):
    from app.core.pagination import encode_keyset
    shop = await Shop.create(client, roles=False)
    for bad in ("abc", "a" * 10_000, "e30=", encode_keyset({"t": "nope", "i": uid()}),
                encode_keyset({"t": "2026-01-01T00:00:00+00:00", "i": "nope"}),
                encode_keyset({"t": "9999-12-31T23:59:59-23:00", "i": uid()}), "%%%", "ey"):
        res = await shop.get(API, cursor=bad)
        assert res.status_code == 400, bad
        assert res.json()["code"] == "VALIDATION_FAILED" and res.json()["details"]["fields"][0]["field"] == "cursor"


async def test_new_rows_between_pages_do_not_duplicate_or_lose_rows(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    await bulk_devices(shop, p, 12, start=NOW - timedelta(days=3))
    first = (await shop.get(API, limit=5)).json()
    newer = await shop.device("NEWER", p, sold_at=NOW - timedelta(hours=1))   # mới hơn tất cả
    older = await shop.device("OLDER", p, sold_at=NOW - timedelta(days=30))   # cũ hơn tất cả
    rest, cursor = [], first["next_cursor"]
    while cursor:
        body = (await shop.get(API, limit=5, cursor=cursor)).json()
        rest += ids_of(body)
        cursor = body["next_cursor"]
    first_ids = ids_of(first)
    assert newer["id"] not in first_ids + rest            # dòng mới chỉ có khi tải lại từ đầu
    assert set(first_ids).isdisjoint(rest) and len(first_ids) + len(rest) - 0 == 12 + 1  # 12 gốc + OLDER
    assert older["id"] == rest[-1]
    assert (await shop.get(API, limit=1)).json()["items"][0]["invoice_detail_id"] == newer["id"]


# ------------------------------------------------------------------ AC-M6-17: danh sách / chi tiết không có hóa đơn chưa hoàn tất
async def test_list_and_detail_exclude_pending_cancelled_nonserial_and_parent(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    pend = await shop.device("SN-P", p, status="PENDING_PAYMENT")
    canc = await shop.device("SN-C", p, status="CANCELLED")
    inv = await shop.invoice([
        {"product_id": p["id"], "serial": None, "warranty_days": 0, "line_type": "COMBO_PARENT", "key": "parent"},
        {"product_id": p["id"], "serial": None, "warranty_days": 0, "key": "plain"},
        {"product_id": p["id"], "serial": "", "warranty_days": 0, "key": "empty"}])
    for status in (None, *STATUSES):
        res = await shop.get(API, **({"status": status} if status else {}))
        assert ids(res) == [] and res.json()["total"] == 0
    for target in (pend["id"], canc["id"], inv["details"]["parent"], inv["details"]["plain"], inv["details"]["empty"]):
        res = await shop.get(f"{API}/{target}")
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
    await db_execute("UPDATE invoices SET status = 'COMPLETED', completed_at = :t WHERE id = :i",
                     t=NOW - timedelta(days=1), i=uuid.UUID(pend["invoice_id"]))
    assert (await shop.get(f"{API}/{pend['id']}")).status_code == 200
    assert ids(await shop.get(API)) == [pend["id"]]


async def test_list_never_crosses_stores(client, monkeypatch):
    freeze(monkeypatch)
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    db = await b.device("ONLY-B", await b.product())
    for status in (None, *STATUSES):
        res = await a.get(API, **({"status": status} if status else {}))
        assert res.status_code == 200 and res.json() == {"items": [], "next_cursor": None, "total": 0}
    assert ids(await b.get(API)) == [db["id"]]


async def test_product_without_track_warranty_but_with_serial_is_listed(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()  # không track_warranty
    d = await shop.device("PLAIN-1", p, days=0)
    assert ids(await shop.get(API, status="NO_WARRANTY")) == [d["id"]]

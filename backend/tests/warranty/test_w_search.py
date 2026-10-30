"""M6 GET /warranty/search (UC-M6-01, AC-M6-01..19, 36, 38)."""
from datetime import date, timedelta

import pytest

from tests.warranty.w_helpers import (
    ITEM_KEYS, NOW, SEARCH, Shop, all_keys, at_vn, bulk_devices, end_of, freeze, uid,
)

pytestmark = pytest.mark.asyncio


def serials(res):
    assert res.status_code == 200, res.text
    return [i["serial"] for i in res.json()["items"]]


# ------------------------------------------------------------------ AC-M6-01, 02, 03, 04
async def test_search_by_serial_exact_case_insensitive_trimmed(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product("Điện thoại X")
    sold = at_vn(date(2026, 10, 28), 14)
    d = await shop.device("SN-889922", p, sold_at=sold, days=365)

    for q in ("SN-889922", "sn-889922", "  SN-889922  ", "Sn-889922"):
        res = await shop.get(SEARCH, q=q)
        assert res.status_code == 200, res.text
        body = res.json()
        assert body["total"] == 1 and body["next_cursor"] is None and len(body["items"]) == 1
        it = body["items"][0]
        assert it["invoice_detail_id"] == d["id"] and it["invoice_id"] == d["invoice_id"]
        assert it["invoice_code"] == d["code"] and it["serial"] == "SN-889922"  # giữ hoa thường gốc
        assert it["product_name"] == "Điện thoại X" and it["product_id"] == p["id"] and it["sku"] == p["sku"]
        assert it["warranty_end_date"] == "2027-10-28T16:59:59Z"
        assert it["sold_at"] == "2026-10-28T07:00:00Z" and it["warranty_start_date"] == "2026-10-28T07:00:00Z"
        assert it["status"] == "ACTIVE" and it["days_remaining"] == (date(2027, 10, 28) - date(2026, 10, 30)).days
        assert it["match_type"] == "SERIAL" and it["line_type"] == "NORMAL" and it["warranty_days"] == 365
        assert it["quantity"] == "1.000" and it["returned_quantity"] == "0.000"
        assert it["customer"] is None and it["combo_parent_product_name"] is None
        assert set(it) == ITEM_KEYS | {"match_type"}


async def test_search_is_exact_not_partial_and_inner_spaces_matter(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    await shop.device("SN-889922", p)
    for q in ("SN 889922", "SN-8899", "889922", "SN-889922X", "N-889922"):
        res = await shop.get(SEARCH, q=q)
        assert res.status_code == 200 and res.json() == {"items": [], "next_cursor": None, "total": 0}


async def test_search_no_result_is_200_empty(client):
    shop = await Shop.create(client, roles=False)
    res = await shop.get(SEARCH, q="NOPE-000")
    assert res.status_code == 200
    assert res.json() == {"items": [], "next_cursor": None, "total": 0}


# ------------------------------------------------------------------ AC-M6-05, 06: SĐT
async def test_search_by_phone_all_forms_same_three_devices_ordered(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product(), await shop.customer("Khách K", "0912345678")
    other = await shop.customer("Khách khác", "0987654321")
    inv1 = await shop.invoice([{"product_id": p["id"], "serial": "PH-1"}, {"product_id": p["id"], "serial": "PH-2"}],
                              sold_at=at_vn(date(2026, 10, 25)), customer_id=k["id"])
    inv2 = await shop.invoice([{"product_id": p["id"], "serial": "PH-3"}], sold_at=at_vn(date(2026, 10, 27)),
                              customer_id=k["id"])
    await shop.device("OTHER-1", p, customer_id=other["id"])
    expected_same_invoice = sorted([inv1["details"]["PH-1"], inv1["details"]["PH-2"]], reverse=True)
    expected = [inv2["details"]["PH-3"]] + expected_same_invoice

    for q in ("0912345678", "+84912345678", "84912345678", "+84 912 345 678", "0912.345.678", " 0912-345-678 "):
        res = await shop.get(SEARCH, q=q)
        assert res.status_code == 200, res.text
        body = res.json()
        assert [i["invoice_detail_id"] for i in body["items"]] == expected, q  # sold_at giảm dần, đồng hạng id giảm dần
        assert {i["match_type"] for i in body["items"]} == {"PHONE"} and body["total"] == 3
        assert body["items"][0]["customer"] == {"id": k["id"], "name": "Khách K", "phone": "0912345678",
                                                "is_deleted": False}


async def test_phone_changed_after_sale_is_found_by_new_phone_only(client, monkeypatch):
    from tests.helpers import db_execute
    import uuid
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product(), await shop.customer("Khách đổi số", "0912345678")
    await shop.device("CH-1", p, customer_id=k["id"])
    await db_execute("UPDATE customers SET phone = '0987654321' WHERE id = :i", i=uuid.UUID(k["id"]))
    assert (await shop.get(SEARCH, q="0912345678")).json()["items"] == []
    res = await shop.get(SEARCH, q="0987654321")
    assert [i["customer"]["phone"] for i in res.json()["items"]] == ["0987654321"]


async def test_phone_search_excludes_soft_deleted_customer_but_serial_and_code_still_find_it(client, monkeypatch):
    """SEC-M6-02 (thay AC-M6-43 cũ): khách xóa mềm không khớp theo SĐT; vẫn tìm được máy bằng serial/mã hóa đơn,
    kết quả chỉ có tên, `phone = null`, `is_deleted = true`."""
    from tests.helpers import db_execute
    import uuid
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    k1 = await shop.customer("Khách cũ", "0912345678")
    m1 = await shop.device("DEL-1", p, customer_id=k1["id"], sold_at=at_vn(date(2026, 10, 20)), code="HD-DEL-1")
    await db_execute("UPDATE customers SET is_deleted = true WHERE id = :i", i=uuid.UUID(k1["id"]))
    k2 = await shop.customer("Khách mới", "0912345678")  # SĐT được tái sử dụng sau khi xóa mềm
    m2 = await shop.device("DEL-2", p, customer_id=k2["id"], sold_at=at_vn(date(2026, 10, 25)))
    items = (await shop.get(SEARCH, q="+84912345678")).json()["items"]
    assert [i["invoice_detail_id"] for i in items] == [m2["id"]]           # chỉ khách chưa xóa
    assert items[0]["customer"] == {"id": k2["id"], "name": "Khách mới", "phone": "0912345678", "is_deleted": False}
    for q in ("DEL-1", "del-1", "HD-DEL-1"):
        found = (await shop.get(SEARCH, q=q)).json()["items"]
        assert [i["invoice_detail_id"] for i in found] == [m1["id"]], q
        assert found[0]["customer"] == {"id": k1["id"], "name": "Khách cũ", "phone": None, "is_deleted": True}
    # khách chỉ còn bản đã xóa: tìm theo SĐT không ra gì
    only = await shop.customer("Chỉ xóa", "0987654321")
    await shop.device("DEL-3", p, customer_id=only["id"])
    await db_execute("UPDATE customers SET is_deleted = true WHERE id = :i", i=uuid.UUID(only["id"]))
    res = await shop.get(SEARCH, q="0987654321")
    assert res.status_code == 200 and res.json() == {"items": [], "next_cursor": None, "total": 0}


@pytest.mark.parametrize("stored,query", [("SN-Đức", "sn-đức"), ("sn-đức", "SN-ĐỨC"), ("SN-İ1", "sn-i̇1"),
                                          ("SN-İ1", "SN-İ1"), ("SN-Straße", "SN-STRASSE"), ("SN-ß", "sn-ß"),
                                          ("SN-ẞ", "sn-ß"), ("SN-ΑΣ", "sn-ας")])
async def test_case_insensitive_uses_postgres_lower_on_both_sides(client, monkeypatch, stored, query):
    """CR-M6-12: kết quả khớp do `lower()` của PostgreSQL ở cả hai phía quyết định, không phải str.lower của Python.
    Mọi cặp (stored, query) ở đây phải khớp đúng như `SELECT lower(a) = lower(b)` của chính DB."""
    from tests.helpers import db_execute
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    await shop.device(stored, await shop.product())
    expected = (await db_execute("SELECT lower(:a) = lower(:b)", a=stored, b=query))[0][0]
    got = serials(await shop.get(SEARCH, q=query))
    assert got == ([stored] if expected else []), (stored, query, expected)
    assert serials(await shop.get(SEARCH, q=stored)) == [stored]  # chính nó luôn khớp


async def test_accent_still_matters_after_postgres_lower(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    await shop.device("SN-Đức", await shop.product())
    assert serials(await shop.get(SEARCH, q="SN-Duc")) == [] and serials(await shop.get(SEARCH, q="SN-Đuc")) == []



# ------------------------------------------------------------------ AC-M6-07: mã hóa đơn
async def test_search_by_invoice_code_case_insensitive_only_serial_lines_completed(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    inv = await shop.invoice([{"product_id": p["id"], "serial": "IC-1", "key": "a"},
                              {"product_id": p["id"], "serial": "IC-2", "key": "b"},
                              {"product_id": p["id"], "serial": None, "warranty_days": 0, "key": "plain"}],
                             code="HD-20261028-0001")
    for q in ("HD-20261028-0001", "hd-20261028-0001", " Hd-20261028-0001 "):
        res = await shop.get(SEARCH, q=q)
        body = res.json()
        assert sorted(i["invoice_detail_id"] for i in body["items"]) == sorted([inv["details"]["a"], inv["details"]["b"]])
        assert {i["match_type"] for i in body["items"]} == {"INVOICE_CODE"} and body["total"] == 2
    no_serial = await shop.invoice([{"product_id": p["id"], "serial": None, "warranty_days": 0}], code="HD-NOSERIAL")
    pending = await shop.invoice([{"product_id": p["id"], "serial": "PEND-1"}], code="HD-PENDING", status="PENDING_PAYMENT")
    for code in ("HD-NOSERIAL", "hd-pending"):
        res = await shop.get(SEARCH, q=code)
        assert res.status_code == 200 and res.json()["items"] == [] and res.json()["total"] == 0
    assert no_serial and pending


# ------------------------------------------------------------------ AC-M6-08: chuỗi mơ hồ
async def test_ambiguous_query_unions_matches_with_match_type(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product(), await shop.customer("Khách B", "0912345678")
    a = await shop.device("0912345678", p, sold_at=at_vn(date(2026, 10, 20)))              # serial = số điện thoại
    c = await shop.device("C-1", p, sold_at=at_vn(date(2026, 10, 27)), customer_id=k["id"])  # khách có SĐT đó
    res = await shop.get(SEARCH, q="0912345678")
    items = res.json()["items"]
    assert [(i["invoice_detail_id"], i["match_type"]) for i in items] == [(c["id"], "PHONE"), (a["id"], "SERIAL")]
    assert res.json()["total"] == 2


async def test_one_row_matching_several_ways_appears_once_with_highest_priority(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product(), await shop.customer("Khách", "0912345678")
    # serial = SĐT của chính khách mua = (mã hóa đơn cũng đặt trùng): khớp cả ba cách
    d = await shop.device("0912345678", p, customer_id=k["id"], code="0912345678")
    items = (await shop.get(SEARCH, q="0912345678")).json()["items"]
    assert [(i["invoice_detail_id"], i["match_type"]) for i in items] == [(d["id"], "SERIAL")]


async def test_invoice_code_beats_phone_when_both_match(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product(), await shop.customer("Khách", "0912345678")
    e = await shop.device("E-1", p, customer_id=k["id"], code="0912345678")  # mã hóa đơn trùng q và SĐT khách trùng q
    f = await shop.device("F-1", p, customer_id=k["id"])                      # chỉ khớp theo SĐT
    items = (await shop.get(SEARCH, q="0912345678")).json()["items"]
    assert {i["invoice_detail_id"]: i["match_type"] for i in items} == {e["id"]: "INVOICE_CODE", f["id"]: "PHONE"}


# ------------------------------------------------------------------ AC-M6-09, 10, 19(b)
async def test_same_serial_other_case_two_products_both_returned_newest_first(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p1, p2 = await shop.product("SP một"), await shop.product("SP hai")
    d1 = await shop.device("SN-1", p1, sold_at=at_vn(date(2026, 10, 10)))
    d2 = await shop.device("sn-1", p2, sold_at=at_vn(date(2026, 10, 20)))
    res = await shop.get(SEARCH, q="Sn-1")
    items = res.json()["items"]
    assert [i["invoice_detail_id"] for i in items] == [d2["id"], d1["id"]]
    assert [i["serial"] for i in items] == ["sn-1", "SN-1"] and {i["status"] for i in items} == {"ACTIVE"}


async def test_sold_returned_and_sold_again_gives_two_records_newest_first(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    h1 = await shop.device("SN-R1", p, sold_at=at_vn(date(2026, 10, 1)), returned=1)
    h2 = await shop.device("SN-R1", p, sold_at=at_vn(date(2026, 10, 15)))
    items = (await shop.get(SEARCH, q="SN-R1")).json()["items"]
    assert [i["invoice_detail_id"] for i in items] == [h2["id"], h1["id"]]
    assert [i["status"] for i in items] == ["ACTIVE", "RETURNED"]
    assert items[1]["days_remaining"] is None and items[1]["returned_quantity"] == "1.000"


# ------------------------------------------------------------------ AC-M6-11, 12, 13: q
@pytest.mark.parametrize("params", [{}, {"q": ""}, {"q": "   "}, {"q": " "}])
async def test_q_missing_or_blank_is_400(client, params):
    shop = await Shop.create(client, roles=False)
    res = await shop.get(SEARCH, **params)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert res.json()["details"]["fields"][0]["field"] == "q"


async def test_q_length_limits_counted_after_trim(client):
    shop = await Shop.create(client, roles=False)
    assert (await shop.get(SEARCH, q="a" * 100)).status_code == 200
    assert (await shop.get(SEARCH, q="  " + "a" * 100 + "  ")).status_code == 200
    for q in ("a" * 101, " " + "a" * 101):
        res = await shop.get(SEARCH, q=q)
        assert res.status_code == 400 and res.json()["details"]["fields"][0]["field"] == "q"
    assert (await shop.get(SEARCH, q="đ" * 100)).status_code == 200  # đếm ký tự, không đếm byte
    assert (await shop.get(SEARCH, q="đ" * 101)).status_code == 400


@pytest.mark.parametrize("q", ["a\x00b", "\x00", "a\nb", "a\rb", "a\tb", "a‮b", "‮", "a​b", "﻿a",
                               "a\u0085b", "a\x1fb", "a\x7fb", "a⁧b", "a‎b"])
async def test_q_control_and_bidi_characters_are_400_never_500(client, q):
    shop = await Shop.create(client, roles=False)
    res = await shop.get(SEARCH, q=q)
    assert res.status_code == 400, (q, res.text)
    assert res.json()["code"] == "VALIDATION_FAILED" and res.json()["details"]["fields"][0]["field"] == "q"


async def test_q_raw_percent_encoded_control_bytes_on_the_wire(client):
    shop = await Shop.create(client, roles=False)
    for enc in ("%00", "%0A", "%0D", "%09", "%E2%80%AE", "%E2%80%8B", "%EF%BB%BF", "%C2%85"):
        res = await client.get(f"{SEARCH}?q=a{enc}b", headers=shop.admin)
        assert res.status_code == 400, enc
    # byte UTF-8 hỏng: không 500
    res = await client.get(f"{SEARCH}?q=%FF%FE", headers=shop.admin)
    assert res.status_code in (200, 400)


# ------------------------------------------------------------------ AC-M6-14, 15: ký tự đặc biệt không phải ký tự đại diện
async def test_wildcards_and_sql_metacharacters_are_literal(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    for s in ("SN-1", "SN-10", "SN_1", "SN%1", "A\\B"):
        await shop.device(s, p)
    for q in ("%", "_", "SN-1%", "SN_", "%1", "S%", "\\", "'", '"', "' OR '1'='1", ";--", "SN-1'; DROP TABLE invoices;--"):
        assert serials(await shop.get(SEARCH, q=q)) == [], q
    assert serials(await shop.get(SEARCH, q="SN_1")) == ["SN_1"]
    assert serials(await shop.get(SEARCH, q="SN%1")) == ["SN%1"]
    assert serials(await shop.get(SEARCH, q="sn-1")) == ["SN-1"]  # không lẫn SN-10 và SN_1
    assert serials(await shop.get(SEARCH, q="a\\b")) == ["A\\B"]


async def test_vietnamese_serial_case_insensitive_but_not_accent_insensitive(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    await shop.device("SN-Đức", p)
    assert serials(await shop.get(SEARCH, q="sn-đức")) == ["SN-Đức"]
    assert serials(await shop.get(SEARCH, q="SN-ĐỨC")) == ["SN-Đức"]
    assert serials(await shop.get(SEARCH, q="SN-Duc")) == []


# ------------------------------------------------------------------ AC-M6-16: cách ly cửa hàng
async def test_search_never_crosses_stores(client, monkeypatch):
    freeze(monkeypatch)
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    pb, kb = await b.product(), await b.customer("Khách B", "0912345678")
    db = await b.device("SN-X", pb, customer_id=kb["id"], code="HD-B-0001")
    for q in ("SN-X", "0912345678", "+84912345678", "HD-B-0001", "hd-b-0001"):
        res = await a.get(SEARCH, q=q)
        assert res.status_code == 200 and res.json() == {"items": [], "next_cursor": None, "total": 0}, q
        assert len((await b.get(SEARCH, q=q)).json()["items"]) == 1
    assert db


# ------------------------------------------------------------------ AC-M6-17: hóa đơn chưa hoàn tất
async def test_pending_and_cancelled_invoices_are_never_found(client, monkeypatch):
    from tests.helpers import db_execute
    import uuid
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    pend = await shop.device("SN-P", p, status="PENDING_PAYMENT")
    canc = await shop.device("SN-C", p, status="CANCELLED")
    for s in ("SN-P", "SN-C"):
        assert serials(await shop.get(SEARCH, q=s)) == []
    assert (await shop.get(SEARCH, q=pend["code"])).json()["items"] == []
    await db_execute("UPDATE invoices SET status = 'COMPLETED', completed_at = :t WHERE id = :i",
                     t=NOW - timedelta(days=1), i=uuid.UUID(pend["invoice_id"]))
    assert serials(await shop.get(SEARCH, q="SN-P")) == ["SN-P"]
    assert canc


# ------------------------------------------------------------------ AC-M6-41: combo
async def test_combo_child_found_parent_line_never(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    combo, part = await shop.product("Combo quà tặng"), await shop.product("Tai nghe")
    inv = await shop.invoice([
        {"product_id": combo["id"], "serial": None, "warranty_days": 0, "line_type": "COMBO_PARENT", "key": "parent"},
        {"product_id": part["id"], "serial": "CB-1", "line_type": "COMBO_CHILD", "parent_key": "parent", "key": "child"},
    ])
    items = (await shop.get(SEARCH, q="CB-1")).json()["items"]
    assert len(items) == 1
    assert items[0]["line_type"] == "COMBO_CHILD" and items[0]["combo_parent_product_name"] == "Combo quà tặng"
    assert items[0]["product_name"] == "Tai nghe"
    by_code = (await shop.get(SEARCH, q=inv["code"])).json()["items"]
    assert [i["invoice_detail_id"] for i in by_code] == [inv["details"]["child"]]


async def test_parent_line_with_serial_is_still_excluded(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    combo = await shop.product()
    await shop.invoice([{"product_id": combo["id"], "serial": "BADPARENT", "line_type": "COMBO_PARENT"}])
    assert serials(await shop.get(SEARCH, q="BADPARENT")) == []


# ------------------------------------------------------------------ AC-M6-38, 36: phân trang
async def test_search_pagination_120_rows_no_duplicates_no_gaps(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p, k = await shop.product(), await shop.customer("Khách 120", "0912345678")
    await bulk_devices(shop, p, 120, start=NOW - timedelta(days=1), per_tick=3, customer_id=k["id"])
    seen, cursor, sizes = [], None, []
    while True:
        params = {"q": "0912345678", "limit": 50, **({"cursor": cursor} if cursor else {})}
        body = (await shop.get(SEARCH, **params)).json()
        assert body["total"] == 120
        sizes.append(len(body["items"]))
        seen += [(i["sold_at"], i["invoice_detail_id"]) for i in body["items"]]
        cursor = body["next_cursor"]
        if cursor is None:
            break
    assert sizes == [50, 50, 20]
    assert len({i for _, i in seen}) == 120
    assert seen == sorted(seen, key=lambda x: (x[0], x[1]), reverse=True)  # sold_at rồi id, cùng giảm dần


async def test_search_cursor_garbage_is_400_and_cursor_never_crosses_stores(client, monkeypatch):
    from app.core.pagination import encode_keyset
    freeze(monkeypatch)
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    ka, kb = await a.customer("KA", "0912345678"), await b.customer("KB", "0912345678")
    await bulk_devices(a, await a.product(), 5, start=NOW - timedelta(days=1), customer_id=ka["id"])
    await bulk_devices(b, await b.product(), 5, start=NOW - timedelta(days=1), customer_id=kb["id"])
    for bad in ("abc", "e30=", "a" * 10_000, encode_keyset({"t": "x", "i": "y"})):
        res = await a.get(SEARCH, q="0912345678", cursor=bad)
        assert res.status_code == 400 and res.json()["details"]["fields"][0]["field"] == "cursor"
    ca = (await a.get(SEARCH, q="0912345678", limit=2)).json()
    assert len(ca["items"]) == 2 and ca["next_cursor"] and ca["total"] == 5
    res = await b.get(SEARCH, q="0912345678", limit=2, cursor=ca["next_cursor"])  # cursor của A dùng ở B
    assert res.status_code == 200
    ids_b = {i["invoice_id"] for i in res.json()["items"]}
    assert ids_b and ids_b.isdisjoint({i["invoice_id"] for i in ca["items"]})
    assert all(i["customer"]["name"] == "KB" for i in res.json()["items"])


@pytest.mark.parametrize("limit,ok", [(1, True), (200, True), (50, True), (0, False), (201, False), (-1, False),
                                      ("abc", False), ("1.5", False), ("", False)])
async def test_search_limit_domain(client, limit, ok):
    shop = await Shop.create(client, roles=False)
    res = await shop.get(SEARCH, q="x", limit=limit)
    if ok:
        assert res.status_code == 200
    else:
        assert res.status_code == 400 and res.json()["details"]["fields"][0]["field"] == "limit"

# Script API hop den M3. Ghep sau m3_lib.py (xem run_m3.sh). Moi dong ket qua: ID|PASS/FAIL/OBS|mo ta|thong tin
A = new_store("a")
adm = A["tok"]
mgr = mkuser(adm, "MANAGER", "mgr")["tok"]
stn = mkuser(adm, "STAFF", "stn")["tok"]
stu = mkuser(adm, "STAFF", "stu", grant=["import.create"])["tok"]
std = mkuser(adm, "STAFF", "std", grant=["debt.pay"])["tok"]
Bs = new_store("b")
bad = Bs["tok"]
CASH = mkacct(adm, "QA M3 cash lon", 500_000_000)
SUP = mksup(adm)


# ---------------------------------------------------------------- SUP
def g_sup():
    r = rq("POST", "/suppliers", adm, {"name": "NCC Ha Noi"})
    expect("M3-SUP-01", r, 201, desc="tao NCC hop le", extra=r["current_debt"] == 0 and r["status"] == "ACTIVE")
    CREATED.append(("supplier", "NCC Ha Noi", r["id"]))
    expect("M3-SUP-02", rq("POST", "/suppliers", adm, {"name": ""}), 400, "VALIDATION_FAILED", "ten rong")
    expect("M3-SUP-03", rq("POST", "/suppliers", adm, {"name": "   "}), 400, "VALIDATION_FAILED", "ten chi khoang trang")
    r = rq("POST", "/suppliers", adm, {"name": "a" * 255}); expect("M3-SUP-04a", r, 201, desc="ten 255 ky tu")
    expect("M3-SUP-04b", rq("POST", "/suppliers", adm, {"name": "a" * 256}), 400, "VALIDATION_FAILED", "ten 256 ky tu")
    for i, (ph, code) in enumerate([("1234567", 400), ("12345678", 201), ("1" * 15, 201), ("1" * 16, 400),
                                    ("abcdefgh", 400), ("0901 234 567", 201), ("+84901234567", 201), ("０９０１２３４５６７", 201)]):
        r = rq("POST", "/suppliers", adm, {"name": uniq("SDT "), "phone": ph})
        expect(f"M3-SUP-05.{i}", r, code, desc=f"SDT '{ph}'", extra=(code != 201 or r["phone"] is not None))
        if code == 201:
            CREATED.append(("supplier", r["name"], r["id"]))
    r = rq("POST", "/suppliers", adm, {"name": uniq("sdtnorm "), "phone": "0901 234-567"})
    T("M3-SUP-05n", r["phone"] == "0901234567", "SDT chuan hoa bo khoang trang/gach", str(r["phone"]))
    expect("M3-SUP-06a", rq("POST", "/suppliers", adm, {"name": "x", "email": "bad"}), 400, "VALIDATION_FAILED", "email sai")
    expect("M3-SUP-06b", rq("POST", "/suppliers", adm, {"name": uniq("mail "), "email": "ncc@example.com"}), 201, desc="email dung")
    r = rq("POST", "/suppliers", adm, {"name": "  Cong ty TNHH Dai Phat Đạt  ", "address": "  1 Le Loi  ", "note": " "})
    T("M3-SUP-07", r["name"] == "Cong ty TNHH Dai Phat Đạt" and r["address"] == "1 Le Loi" and r["note"] is None,
      "ten co dau + trim; address trim; note chi khoang trang -> null", f"{r['name']!r} {r['address']!r} {r['note']!r}")
    CREATED.append(("supplier", r["name"], r["id"]))
    n1 = uniq("Trung ten ")
    r1 = rq("POST", "/suppliers", adm, {"name": n1}); r2 = rq("POST", "/suppliers", adm, {"name": n1})
    OBS("M3-SUP-08", "NCC trung ten trong cung cua hang (dac ta khong cam, khong co unique)", f"lan1 {r1.code}, lan2 {r2.code}")
    CREATED.append(("supplier", n1, r1["id"]))
    if r2.code == 201:
        CREATED.append(("supplier", n1 + " (2)", r2["id"]))
    r = rq("GET", "/suppliers", adm, params={"q": "dai phat"})
    T("M3-SUP-09a", any("Dai Phat" in i["name"] for i in r["items"]), "q khong dau hoa/thuong tim ra theo ten", str(len(r["items"])))
    r = rq("GET", "/suppliers", adm, params={"q": "Đạt"})
    T("M3-SUP-09b", any("Đạt" in i["name"] for i in r["items"]), "q co dau tieng Viet", str(len(r["items"])))
    r = rq("GET", "/suppliers", adm, params={"q": "0901234567"})
    T("M3-SUP-09c", len(r["items"]) >= 1, "q theo SDT", str(len(r["items"])))
    r = rq("GET", "/suppliers", adm, params={"q": "%"})
    OBS("M3-SUP-09d", "q='%' (ky tu LIKE) ", f"HTTP {r.code} n={len((r.data or {}).get('items', []))}")
    # filter
    s_debt = mksup(adm, uniq("CoNo ")); p = mkprod(adm)
    rcpt(adm, s_debt, [line(p, 1, 1000)], paid=0)
    r = rq("GET", "/suppliers", adm, params={"has_debt": "true"}); ids = [i["id"] for i in r["items"]]
    T("M3-SUP-17a", s_debt in ids and SUP not in ids, "has_debt=true chi NCC con no", f"{len(ids)}")
    r = rq("GET", "/suppliers", adm, params={"has_debt": "false"}); ids = [i["id"] for i in r["items"]]
    T("M3-SUP-17b", SUP in ids and s_debt not in ids, "has_debt=false chi NCC khong no", f"{len(ids)}")
    rr = rq("GET", "/suppliers", adm, params={"hasDebt": "true"}); rr2 = rq("GET", "/suppliers", adm, params={"has_debt": "true"})
    OBS("M3-SUP-17c", "ten tham so hasDebt (camelCase theo roadmap) vs has_debt", f"hasDebt tra {len(rr['items'])} dong; has_debt tra {len(rr2['items'])} dong; tong khong loc {len(rq('GET','/suppliers',adm)['items'])}")
    sx = mksup(adm, uniq("Ngung ")); rq("PATCH", f"/suppliers/{sx}", adm, {"status": "INACTIVE"})
    r = rq("GET", "/suppliers", adm, params={"status": "INACTIVE"}); ids = [i["id"] for i in r["items"]]
    T("M3-SUP-17d", sx in ids and SUP not in ids, "status=INACTIVE", f"{len(ids)}")
    r = rq("GET", "/suppliers", adm, params={"status": "ACTIVE"}); ids = [i["id"] for i in r["items"]]
    T("M3-SUP-17e", sx not in ids and SUP in ids, "status=ACTIVE", f"{len(ids)}")
    expect("M3-SUP-17f", rq("GET", "/suppliers", adm, params={"status": "XYZ"}), 400, "VALIDATION_FAILED", "status la")
    # detail
    r = rq("GET", f"/suppliers/{s_debt}", adm)
    T("M3-SUP-18", r.code == 200 and len(r["recent_receipts"]) == 1 and len(r["open_debts"]) == 1 and r["current_debt"] == 1000,
      "chi tiet: 1 phieu gan day, 1 khoan no mo, currentDebt 1000", r.short(200))
    # patch
    s2 = mksup(adm, uniq("Patch ")); rq("PATCH", f"/suppliers/{s2}", adm, {"phone": "0912345678", "note": "ghi chu"})
    r = rq("PATCH", f"/suppliers/{s2}", adm, {"name": None, "phone": None})
    T("M3-SUP-19a", r.code == 200 and r["name"] and r["phone"] is None and r["note"] == "ghi chu", "PATCH name=null giu ten; phone=null xoa", r.short(160))
    expect("M3-SUP-19b", rq("PATCH", f"/suppliers/{s2}", adm, {"name": ""}), 400, "VALIDATION_FAILED", "PATCH ten rong")
    expect("M3-SUP-19c", rq("PATCH", f"/suppliers/{s2}", adm, {"status": "DELETED"}), 400, "VALIDATION_FAILED", "PATCH status khong hop le")
    expect("M3-SUP-19d", rq("PATCH", f"/suppliers/{s2}", adm, {"current_debt": 5}), 400, "VALIDATION_FAILED", "PATCH currentDebt (khong cho sua tay)")
    r = rq("PATCH", f"/suppliers/{s2}", adm, {"status": "INACTIVE"}); expect("M3-SUP-19e", r, 200, desc="INACTIVE (khong no)", extra=r["status"] == "INACTIVE")
    # delete
    s3 = mksup(adm, uniq("Xoa ")); expect("M3-SUP-10a", rq("DELETE", f"/suppliers/{s3}", adm), 204, desc="xoa NCC chua co phieu")
    expect("M3-SUP-10b", rq("GET", f"/suppliers/{s3}", adm), 404, "NOT_FOUND", "GET NCC da xoa")
    expect("M3-SUP-10c", rq("DELETE", f"/suppliers/{s3}", adm), 404, "NOT_FOUND", "xoa lan hai")
    expect("M3-SUP-10d", rq("PATCH", f"/suppliers/{s3}", adm, {"name": "x"}), 404, "NOT_FOUND", "PATCH NCC da xoa")
    T("M3-SUP-10e", s3 not in [i["id"] for i in rq("GET", "/suppliers", adm, params={"limit": 200})["items"]], "NCC da xoa khong con trong danh sach")
    r = rcpt(adm, s3, [line(mkprod(adm), 1, 1000)]); expect("M3-SUP-16", r, 404, "NOT_FOUND", "lap phieu voi NCC da xoa")
    expect("M3-SUP-11", rq("DELETE", f"/suppliers/{s_debt}", adm), 422, "SUPPLIER_HAS_DEBT", "xoa NCC con no")
    s4 = mksup(adm, uniq("DaCoPhieu ")); p4 = mkprod(adm)
    rc = rcpt(adm, s4, [line(p4, 1, 1000)], paid=1000, acct=CASH)
    expect("M3-SUP-12", rq("DELETE", f"/suppliers/{s4}", adm), 422, "SUPPLIER_HAS_RECEIPTS", "xoa NCC co phieu COMPLETED, het no")
    rq("POST", f"/import-receipts/{rc['id']}/cancel", adm, {"reason": "qa"})
    expect("M3-SUP-13", rq("DELETE", f"/suppliers/{s4}", adm), 204, desc="xoa NCC sau khi huy het phieu")
    s5 = mksup(adm, uniq("NgungNo "))
    rcpt(adm, s5, [line(mkprod(adm), 1, 500)], paid=0)
    r = rq("PATCH", f"/suppliers/{s5}", adm, {"status": "INACTIVE"})
    expect("M3-SUP-14", r, 200, desc="chuyen INACTIVE khi con no", extra=r["status"] == "INACTIVE" and r["current_debt"] == 500)
    r = rcpt(adm, s5, [line(mkprod(adm), 1, 500)])
    expect("M3-SUP-15", r, 422, "SUPPLIER_INACTIVE", "lap phieu voi NCC INACTIVE")
    # dang xoa/ngung roi kich hoat lai
    r = rq("PATCH", f"/suppliers/{s5}", adm, {"status": "ACTIVE"}); expect("M3-SUP-15b", r, 200, desc="kich hoat lai NCC")
    expect("M3-SUP-15c", rcpt(adm, s5, [line(mkprod(adm), 1, 500)]), 201, desc="sau khi ACTIVE lai lap duoc phieu")
    # ID khong hop le
    expect("M3-SUP-20", rq("GET", "/suppliers/not-a-uuid", adm), 400, "VALIDATION_FAILED", "id NCC khong phai UUID")
    expect("M3-SUP-21", rq("GET", f"/suppliers/{u7()}", adm), 404, "NOT_FOUND", "id NCC ngau nhien")


# ---------------------------------------------------------------- RCP
def g_rcp():
    # RCP-01 = AC-1
    c5 = mkacct(adm, uniq("QA ket 5tr "), 5_000_000); s = mksup(adm); p = mkprod(adm, purchase_price=0)
    r = rcpt(adm, s, [line(p, "100", 100_000)], paid=4_000_000, acct=c5)
    ok = r.code == 201 and r["total_amount"] == 10_000_000 and r["paid_amount"] == 4_000_000 and r["debt_amount"] == 6_000_000 \
        and r["supplier_debt_id"] and r["debt_status"] == "UNPAID" and r["debt_remain_amount"] == 6_000_000 and r["status"] == "COMPLETED"
    T("M3-RCP-01a", ok, "AC-1: phieu 10tr, tra 4tr: tong/tra/no/debt UNPAID 6tr", r.short(260))
    T("M3-RCP-01b", stock(adm, p) == Decimal("100"), "AC-1: ton tang 100", str(stock(adm, p)))
    T("M3-RCP-01c", bal(adm, c5) == 1_000_000, "AC-1: ket con 1.000.000", str(bal(adm, c5)))
    T("M3-RCP-01d", sup_debt(adm, s) == 6_000_000, "AC-1: Supplier.currentDebt = 6.000.000", str(sup_debt(adm, s)))
    d = rq("GET", f"/import-receipts/{r['id']}", adm)
    T("M3-RCP-01e", d["debt"]["remain_amount"] == 6_000_000 and d["debt"]["status"] == "UNPAID" and len(d["lines"]) == 1
      and d["lines"][0]["amount"] == 10_000_000, "AC-1: chi tiet phieu: dung mot SupplierDebt UNPAID con 6tr", d.short(200))
    T("M3-RCP-01f", avg(adm, p) == 100_000 and prod(adm, p)["purchase_price"] == 100_000, "AC-1: gia von 100.000 (ton cu 0), purchasePrice 100.000")
    tx = [t for t in txns(adm, c5) if t["txn_type"] == "IMPORT_PAYMENT"]
    T("M3-RCP-01g", len(tx) == 1 and tx[0]["signed_amount"] == -4_000_000 and tx[0]["balance_after"] == 1_000_000 and tx[0]["ref_id"] == r["id"],
      "so cai: 1 dong IMPORT_PAYMENT -4.000.000, so du sau 1.000.000, ref = phieu", str(tx)[:200])
    mv = moves(adm, p)
    T("M3-RCP-01h", len(mv) == 1 and mv[0]["movement_type"] == "IMPORT_IN" and mv[0]["quantity"] == "100.000" and mv[0]["unit_cost"] == 100_000,
      "so kho: 1 dong IMPORT_IN +100", str(mv)[:200])
    # RCP-02 hai dong
    p1 = mkprod(adm); p2 = mkprod(adm)
    r = rcpt(adm, s, [line(p1, 3, 12_345), line(p2, "2.5", 40_000)], paid=0)
    T("M3-RCP-02", r.code == 201 and r["total_amount"] == 3 * 12_345 + 100_000 and r["paid_amount"] == 0 and r["debt_amount"] == r["total_amount"],
      "hai dong: tong = tong thanh tien (137035), khong tra -> no toan bo", r.short(200))
    # RCP-03 tra du
    r = rcpt(adm, s, [line(mkprod(adm), 5, 1000)], paid=5000, acct=CASH)
    T("M3-RCP-03", r.code == 201 and r["debt_amount"] == 0 and r["supplier_debt_id"] is None and r["debt_status"] is None
      and r["debt_remain_amount"] == 0, "tra du: khong tao SupplierDebt", r.short(220))
    # RCP-04/05 lam tron
    r = rcpt(adm, s, [line(mkprod(adm), "0.5", 1)]); T("M3-RCP-04", r.code == 201 and r["total_amount"] == 1, "0,5 x 1 = 0,5 lam tron len 1 (half up)", r.short(120))
    r = rcpt(adm, s, [line(mkprod(adm), "0.333", 100)]); T("M3-RCP-05", r.code == 201 and r["total_amount"] == 33, "0,333 x 100 = 33,3 -> 33", r.short(120))
    r = rcpt(adm, s, [line(mkprod(adm), "0.005", 100)]); T("M3-RCP-05b", r.code == 201 and r["total_amount"] == 1, "0,005 x 100 = 0,5 -> 1", r.short(120))
    r = rcpt(adm, s, [line(mkprod(adm), "0.004", 100)]); T("M3-RCP-05c", r.code == 201 and r["total_amount"] == 0 and r["debt_amount"] == 0, "0,004 x 100 = 0,4 -> 0 (phieu tong 0)", r.short(200))
    OBS("M3-RCP-05d", "phieu tong 0 dong (thanh tien lam tron ve 0): chap nhan, khong tao no", r.short(150))
    # RCP-06 ma phieu
    ra = rcpt(adm, s, [line(mkprod(adm), 1, 1)]); rb = rcpt(adm, s, [line(mkprod(adm), 1, 1)])
    import re
    na = int(ra["receipt_code"][2:]); nb = int(rb["receipt_code"][2:])
    T("M3-RCP-06", re.fullmatch(r"PN\d{6}", ra["receipt_code"]) and nb == na + 1, "ma phieu PNxxxxxx tang dan", f"{ra['receipt_code']} {rb['receipt_code']}")
    # RCP-07 purchasePrice = dong cuoi
    p7 = mkprod(adm)
    rcpt(adm, s, [line(p7, 1, 100), line(p7, 1, 120)])
    T("M3-RCP-07", prod(adm, p7)["purchase_price"] == 120, "purchasePrice = don gia dong nhap cuoi (120)", str(prod(adm, p7)["purchase_price"]))
    # RCP-08 list/detail
    r = rq("GET", "/import-receipts", adm, params={"supplier_id": s}); n = len(r["items"])
    T("M3-RCP-08a", n >= 5 and all(i["supplier"]["id"] == s for i in r["items"]), "list loc supplier_id", f"{n}")
    r2 = rq("GET", "/import-receipts", adm, params={"supplierId": s}); n2 = len(r2["items"])
    OBS("M3-RCP-08b", "tham so camelCase supplierId (roadmap 6.3) bi bo qua im lang; API dung supplier_id (Android cung dung supplier_id)", f"supplier_id -> {n} dong, supplierId -> {n2} dong (khong loc)")
    r = rq("GET", "/import-receipts", adm, params={"status": "CANCELLED"}); T("M3-RCP-08c", all(i["status"] == "CANCELLED" for i in r["items"]), "loc status=CANCELLED", str(len(r["items"])))
    r = rq("GET", "/import-receipts", adm, params={"q": "PN0000"}); OBS("M3-RCP-08d", "q ma phieu", f"{len(r['items'])} dong")
    r = rq("GET", "/import-receipts", adm, params={"from": dstr(0), "to": dstr(0)}); T("M3-RCP-08e", len(r["items"]) >= 5, "loc from=to=hom nay (gio VN)", str(len(r["items"])))
    r = rq("GET", "/import-receipts", adm, params={"from": dstr(1)}); T("M3-RCP-08f", len(r["items"]) == 0, "from = ngay mai: rong", str(len(r["items"])))
    r = rq("GET", "/import-receipts", adm, params={"limit": 2}); T("M3-RCP-08g", len(r["items"]) == 2, "phan trang limit=2", r.short(100))
    nc = (r.data or {}).get("next_cursor") or (r.data or {}).get("nextCursor")
    if nc:
        r2 = rq("GET", "/import-receipts", adm, params={"limit": 2, "cursor": nc})
        T("M3-RCP-08h", r2.code == 200 and r2["items"][0]["id"] != r["items"][0]["id"], "trang 2 khac trang 1", "")
    else:
        OBS("M3-RCP-08h", "khong thay cursor trong response", str(list((r.data or {}).keys())))
    # RCP-09 them nhanh san pham (POST /products voi product.write) roi nhap
    pn = mkprod(mgr, name=uniq("Them nhanh "), purchase_price=90_000)
    r = rcpt(mgr, s, [line(pn, 2, 95_000)], paid=0)
    T("M3-RCP-09a", r.code == 201 and stock(adm, pn) == Decimal("2"), "MANAGER them san pham moi (product.write) roi nhap 2", r.short(120))
    rr = rq("POST", "/products", stu, {"name": uniq("Them nhanh stu "), "sku": uniq("QK"), "selling_price": 1000})
    expect("M3-RCP-09b", rr, 403, "PERMISSION_DENIED", "STAFF uy quyen chi import.create khong tao duoc san pham (can product.write)")
    # RCP-10..19 pairwise: vai tro x tra {0,mot phan,du} x loai tai khoan {CASH,BANK} x trackExpiry
    bank = mkacct(adm, uniq("QA bank "), 50_000_000, "BANK")
    combos = [("adm", adm, 0, "CASH", False), ("mgr", mgr, 500, "BANK", True), ("stu", stu, 1000, "CASH", True),
              ("adm", adm, 500, "BANK", False), ("mgr", mgr, 1000, "CASH", False), ("stu", stu, 0, "BANK", True),
              ("adm", adm, 1000, "BANK", True), ("stu", stu, 500, "CASH", False), ("mgr", mgr, 0, "CASH", True)]
    for i, (nm, tk, paid, typ, te) in enumerate(combos):
        pp = mkprod(adm, track_expiry=te); acc = CASH if typ == "CASH" else bank
        b0 = bal(adm, acc); d0 = sup_debt(adm, s)
        r = rcpt(tk, s, [line(pp, 10, 100, "PW1" if te else None, dstr(200) if te else None)], paid=paid, acct=acc if paid else None)
        ok = r.code == 201 and bal(adm, acc) == b0 - paid and sup_debt(adm, s) == d0 + (1000 - paid) and stock(adm, pp) == 10
        T(f"M3-RCP-{10 + i}", ok, f"pairwise vai tro={nm} tra={paid}/1000 {typ} trackExpiry={te}", r.short(100) if not ok else "")


# ---------------------------------------------------------------- BVA
def g_bva():
    s = SUP
    def one(tid, qty, price, code, err=None, desc="", paid=0, **kw):
        p = mkprod(adm)
        r = rcpt(adm, s, [line(p, qty, price)], paid=paid, acct=(CASH if paid else None), **kw)
        expect(tid, r, code, err, desc)
        return r, p
    one("M3-BVA-01", 0, 1000, 400, "VALIDATION_FAILED", "so luong 0")
    one("M3-BVA-02", -1, 1000, 400, "VALIDATION_FAILED", "so luong -1")
    r, p = one("M3-BVA-03", "0.001", 1000, 201, None, "so luong 0,001 (nho nhat)")
    T("M3-BVA-03b", r.code == 201 and stock(adm, p) == Decimal("0.001") and r["total_amount"] == 1, "0,001 x 1000 = 1; ton 0,001")
    one("M3-BVA-04", "0.0001", 1000, 400, "VALIDATION_FAILED", "so luong 4 chu so thap phan")
    one("M3-BVA-05", "1000000000", 0, 201, None, "so luong = MAX 1 ty")
    one("M3-BVA-06", "1000000000.001", 1, 400, "VALIDATION_FAILED", "so luong MAX + 0,001")
    r, p = one("M3-BVA-07", 1, 0, 201, None, "don gia 0 (bien duoi)")
    T("M3-BVA-07b", avg(adm, p) == 0 and r["total_amount"] == 0, "don gia 0 -> gia von 0")
    one("M3-BVA-08", 1, -1, 400, "VALIDATION_FAILED", "don gia -1")
    one("M3-BVA-09", 1, 999_999_999_999, 201, None, "don gia = MAX_UNIT_PRICE")
    one("M3-BVA-10", 1, 1_000_000_000_000, 400, "VALIDATION_FAILED", "don gia MAX+1")
    one("M3-BVA-11", "abc", 1000, 400, "VALIDATION_FAILED", "so luong chuoi")
    one("M3-BVA-12", "1.500", 1000, 201, None, "so luong 1.500 (3 so le)")
    one("M3-BVA-13", 1, 1.5, 400, "VALIDATION_FAILED", "don gia thap phan 1.5")
    one("M3-BVA-14", "1000000000", 999_999_999_999, 400, "VALIDATION_FAILED", "thanh tien vuot gioi han (1e9 x ~1e12)")
    one("M3-BVA-14b", 1, "1000", 201, None, "don gia dang chuoi so '1000' (coerce)")
    one("M3-BVA-14c", None, 1000, 400, "VALIDATION_FAILED", "so luong null")
    # tra ngay: tong = 10.000
    def pay(tid, paid, code, err=None, desc="", acct=True):
        p = mkprod(adm); b0 = bal(adm, CASH); d0 = sup_debt(adm, s)
        r = rcpt(adm, s, [line(p, 10, 1000)], paid=paid, acct=CASH if acct else None)
        ok = expect(tid, r, code, err, desc)
        if code == 201:
            T(tid + "b", r["debt_amount"] == 10_000 - paid and bal(adm, CASH) == b0 - paid and sup_debt(adm, s) == d0 + 10_000 - paid
              and (r["supplier_debt_id"] is not None) == (paid < 10_000), "no = tong - tra; ket, currentDebt dung; co/khong SupplierDebt", r.short(100))
        else:
            T(tid + "b", bal(adm, CASH) == b0 and sup_debt(adm, s) == d0 and stock(adm, p) == 0, "bi tu choi: ket, no, ton khong doi", "")
    pay("M3-BVA-20", 0, 201, None, "tra ngay 0 (co chon tai khoan)")
    pay("M3-BVA-21", 9_999, 201, None, "tra ngay = tong - 1")
    pay("M3-BVA-22", 10_000, 201, None, "tra ngay = tong")
    pay("M3-BVA-23", 10_001, 422, "IMPORT_PAID_EXCEEDS_TOTAL", "tra ngay = tong + 1 (AC-4)")
    pay("M3-BVA-24", -1, 400, "VALIDATION_FAILED", "tra ngay = -1")
    pay("M3-BVA-25", 5_000, 422, "IMPORT_ACCOUNT_REQUIRED", "tra ngay > 0 khong chon tai khoan", acct=False)
    pay("M3-BVA-26", "5000.5", 400, "VALIDATION_FAILED", "tra ngay thap phan")
    p = mkprod(adm); r = rcpt(adm, s, [line(p, 1, 1000)], paid=0, due_date=dstr(30))
    d = rq("GET", f"/import-receipts/{r['id']}", adm)
    T("M3-BVA-27a", r.code == 201 and d["debt"]["due_date"] == dstr(30), "due_date duoc luu khi con no", d.short(100))
    p = mkprod(adm); r = rcpt(adm, s, [line(p, 1, 1000)], paid=1000, acct=CASH, due_date=dstr(30))
    T("M3-BVA-27b", r.code == 201 and r["supplier_debt_id"] is None, "due_date bi bo qua khi khong con no", r.short(100))
    # thoi diem nhap
    def when(tid, dt, code, err=None, desc=""):
        p = mkprod(adm); r = rcpt(adm, s, [line(p, 1, 1000)], import_time=dt); expect(tid, r, code, err, desc); return r
    when("M3-BVA-30", iso(days(-29)), 201, None, "importTime = now - 29 ngay")
    when("M3-BVA-31", iso(days(-31)), 422, "IMPORT_TIME_INVALID", "importTime = now - 31 ngay")
    when("M3-BVA-32", iso(days(1)), 422, "IMPORT_TIME_INVALID", "importTime = ngay mai")
    when("M3-BVA-33", iso(days(0) + __import__("datetime").timedelta(minutes=4)), 201, None, "importTime = now + 4 phut (do lech dong ho)")
    when("M3-BVA-34", iso(days(0) + __import__("datetime").timedelta(minutes=6)), 422, "IMPORT_TIME_INVALID", "importTime = now + 6 phut")
    when("M3-BVA-35", "2026-10-27T10:00:00", 400, "VALIDATION_FAILED", "importTime khong co mui gio")
    when("M3-BVA-35b", "0001-01-01T00:00:00Z", 422, "IMPORT_TIME_INVALID", "importTime nam 0001")
    when("M3-BVA-35c", "khong-phai-ngay", 400, "VALIDATION_FAILED", "importTime chuoi")
    r = when("M3-BVA-37", iso(days(-3)), 201, None, "importTime qua khu gan hop le")
    T("M3-BVA-37b", r["import_time"].startswith(iso(days(-3))[:10]), "import_time luu dung gia tri da chon", r["import_time"] if r.code == 201 else "")
    p = mkprod(adm); r = rcpt(adm, s, [line(p, 1, 1000)], paid=0, due_date=dstr(-1))
    expect("M3-BVA-36", r, 400, "VALIDATION_FAILED", "due_date truoc ngay nhap")
    p = mkprod(adm); r = rcpt(adm, s, [line(p, 1, 1000)], paid=0, import_time=iso(days(-10)), due_date=dstr(-5))
    expect("M3-BVA-36b", r, 201, None, "due_date sau ngay nhap lui (-5 >= -10)")
    p = mkprod(adm); r = rcpt(adm, s, [line(p, 1, 1000)], paid=0, due_date=dstr(0))
    expect("M3-BVA-36c", r, 201, None, "due_date = hom nay (bien)")


# ---------------------------------------------------------------- DEC
def g_dec():
    s = SUP
    def trial(tid, acc, paid, code, err=None, desc="", user=adm):
        p = mkprod(adm); b0 = bal(adm, acc) if acc not in (None,) and len(str(acc)) > 30 and rq("GET", f"/accounts/{acc}", adm).code == 200 else None
        d0 = sup_debt(adm, s)
        r = rcpt(user, s, [line(p, 1, paid)], paid=paid, acct=acc)
        expect(tid, r, code, err, desc)
        if b0 is not None:
            T(tid + "b", bal(adm, acc) == (b0 - paid if code == 201 else b0) and sup_debt(adm, s) == (d0 if code != 201 else d0) and
              (stock(adm, p) == (1 if code == 201 else 0)), "so du/no/ton dung sau ket qua", f"bal {bal(adm, acc)}")
        return r, p
    a_ok = mkacct(adm, uniq("DEC du "), 1_000_000)
    trial("M3-DEC-01", a_ok, 600_000, 201, None, "ACTIVE, du so du")
    a_eq = mkacct(adm, uniq("DEC vua "), 500_000)
    r, _ = trial("M3-DEC-02", a_eq, 500_000, 201, None, "ACTIVE, tra dung bang so du -> so du 0")
    T("M3-DEC-02b", bal(adm, a_eq) == 0, "so du = 0")
    a_lo = mkacct(adm, uniq("DEC thieu "), 499_999)
    n0 = len(txns(adm, a_lo))
    r, p = trial("M3-DEC-03", a_lo, 500_000, 422, "ACCOUNT_BALANCE_INSUFFICIENT", "thieu 1 dong, khong allowNegative (AC-4)")
    T("M3-DEC-03c", len(txns(adm, a_lo)) == n0 and len(rq("GET", "/import-receipts", adm, params={"limit": 200})["items"]) > 0, "khong ghi so cai khi bi tu choi")
    T("M3-DEC-03d", "balance" not in (r.details or {}), "loi khong lo so du tai khoan (chi required)", str(r.details))
    a_neg = mkacct(adm, uniq("DEC am "), 100_000, "BANK", allow_neg=True)
    r, p = trial("M3-DEC-04", a_neg, 500_000, 201, None, "thieu nhung allowNegative -> cho am")
    T("M3-DEC-04b", bal(adm, a_neg) == -400_000, "so du am -400.000", str(bal(adm, a_neg)))
    a_in = mkacct(adm, uniq("DEC inactive "), 1_000_000, "BANK")
    rq("PATCH", f"/accounts/{a_in}", adm, {"status": "INACTIVE"})
    trial("M3-DEC-05", a_in, 1000, 422, "ACCOUNT_CLOSED", "tai khoan INACTIVE")
    a_cl = mkacct(adm, uniq("DEC closed "), 0, "BANK"); rq("POST", f"/accounts/{a_cl}/close", adm)
    trial("M3-DEC-06", a_cl, 1000, 422, "ACCOUNT_CLOSED", "tai khoan CLOSED")
    b_acc = mkacct(bad, uniq("DEC B "), 10_000_000)
    trial("M3-DEC-07", b_acc, 1000, 404, "NOT_FOUND", "tai khoan cua cua hang khac")
    trial("M3-DEC-08", a_cl, 0, 201, None, "tra 0 voi tai khoan CLOSED: khong dung tai khoan nen duoc")
    trial("M3-DEC-09", u7(), 1000, 404, "NOT_FOUND", "tai khoan khong ton tai")
    # so du khong doi khi thieu 1 dong roi bu
    rq("POST", f"/accounts/{a_lo}/adjust", adm, {"new_balance": 500_000, "reason": "qa"}) if False else None
    T("M3-DEC-10", bal(adm, a_lo) == 499_999, "tai khoan bi tu choi giu nguyen so du", str(bal(adm, a_lo)))
    # MC/DC: ensure_balance_sufficient duoc dung cho cac module khac; M3 kiem truc tiep: so du < paid & !allowNeg
    # (a) so du>=paid, (b) so du<paid&!neg, (c) so du<paid&neg => da co DEC-01/02, 03, 04
    # DEC-11: allowNegative + so du am san: tiep tuc tru
    r, _ = trial("M3-DEC-11", a_neg, 1000, 201, None, "so du da am (allowNegative): van tra duoc")
    # DEC-12: BANK khong allowNegative, mac dinh
    a_bk = mkacct(adm, uniq("DEC bank "), 1000, "BANK")
    trial("M3-DEC-12", a_bk, 1001, 422, "ACCOUNT_BALANCE_INSUFFICIENT", "BANK mac dinh khong am: thieu 1 dong")


# ---------------------------------------------------------------- COST
def g_cost():
    s = SUP
    p = mkprod(adm)
    rcpt(adm, s, [line(p, 10, 80_000)])
    T("M3-COST-00", avg(adm, p) == 80_000, "tien de: ton 10 gia von 80.000", str(avg(adm, p)))
    r = rcpt(adm, s, [line(p, 10, 100_000)])
    T("M3-COST-01a", avg(adm, p) == 90_000, "AC-2: gia von moi = 90.000", str(avg(adm, p)))
    mv = moves(adm, p)
    last = [m for m in mv if m["ref_id"] == r["id"]]
    T("M3-COST-01b", len(last) == 1 and last[0]["unit_cost"] == 100_000 and last[0]["quantity"] == "10.000" and last[0]["balance_after"] == "20.000",
      "AC-2: StockMovement.unit_cost = 100.000, balance_after 20", str(last)[:200])
    T("M3-COST-01c", prod(adm, p)["purchase_price"] == 100_000 and stock(adm, p) == 20, "purchasePrice 100.000, ton 20")
    p2 = mkprod(adm); rcpt(adm, s, [line(p2, 5, 77_777)])
    T("M3-COST-02", avg(adm, p2) == 77_777, "ton 0: gia von = gia nhap 77.777", str(avg(adm, p2)))
    p3 = mkprod(adm); rcpt(adm, s, [line(p3, 10, 80_000), line(p3, 10, 100_000)])
    T("M3-COST-03", avg(adm, p3) == 90_000 and prod(adm, p3)["purchase_price"] == 100_000 and stock(adm, p3) == 20,
      "hai dong cung SP trong 1 phieu: ap tuan tu -> 90.000", str(avg(adm, p3)))
    p4 = mkprod(adm); rcpt(adm, s, [line(p4, 1, 1)]); rcpt(adm, s, [line(p4, 1, 2)])
    T("M3-COST-04a", avg(adm, p4) == 2, "lam tron half up: (1*1+2)/2 = 1,5 -> 2", str(avg(adm, p4)))
    p4b = mkprod(adm); rcpt(adm, s, [line(p4b, 1, 2)]); rcpt(adm, s, [line(p4b, 2, 3)])
    T("M3-COST-04b", avg(adm, p4b) == 3, "(2+6)/3 = 2,667 -> 3", str(avg(adm, p4b)))
    p4c = mkprod(adm); rcpt(adm, s, [line(p4c, 3, 100)]); rcpt(adm, s, [line(p4c, 4, 101)])
    T("M3-COST-04c", avg(adm, p4c) == 101, "(300+404)/7 = 100,571 -> 101", str(avg(adm, p4c)))
    p5 = mkprod(adm); rcpt(adm, s, [line(p5, 10, 100_000)]); rcpt(adm, s, [line(p5, 10, 0)])
    T("M3-COST-05", avg(adm, p5) == 50_000 and prod(adm, p5)["purchase_price"] == 0, "nhap qua tang gia 0: gia von 50.000, purchasePrice 0", str(avg(adm, p5)))
    p6 = mkprod(adm); rcpt(adm, s, [line(p6, "0.5", 1000)]); rcpt(adm, s, [line(p6, "1.5", 2000)])
    T("M3-COST-06", avg(adm, p6) == 1750 and stock(adm, p6) == Decimal("2"), "so luong thap phan: (0,5*1000+3000)/2 = 1750", str(avg(adm, p6)))
    p7 = mkprod(adm); rcpt(adm, s, [line(p7, "0.003", 1)]); rcpt(adm, s, [line(p7, "0.007", 3)])
    T("M3-COST-07", avg(adm, p7) == 2, "ton 0,003@1 + 0,007@3: (0,003+0,021)/0,01 = 2,4 -> 2 (thanh tien dong lam tron: 0,003*1=0 )", str(avg(adm, p7)))
    OBS("M3-COST-07b", "gia von tinh bang thanh tien da lam tron cua dong nhap (amount), khong dung qty*price chua lam tron (BR-PRD-06 ghi 'so luong nhap x gia nhap')",
        f"gia von thuc te {avg(adm, p7)}; theo cong thuc thuan (0,003*1 + 0,007*3)/0,01 = 2,4 -> 2")
    # gia von hien/an theo product.write
    pb = mkprod(adm); rcpt(adm, s, [line(pb, 3, 1000)])
    for nm, tk, exp_ in [("ADMIN", adm, True), ("MANAGER", mgr, True), ("STAFF khong co", stn, False), ("STAFF import.create", stu, None), ("STAFF debt.pay", std, None)]:
        d = prod(tk, pb) if tk != std else rq("GET", f"/products/{pb}", tk).data
        has = bool(d) and ("average_cost" in d or "purchase_price" in d)
        if exp_ is None:
            OBS(f"M3-COST-09-{nm}", f"{nm} thay gia nhap/gia von tren GET /products", str(has))
        else:
            T(f"M3-COST-09-{nm}", has == exp_, f"{nm}: thay gia von = {exp_}", str(has))
    # phieu nhap tra ve gia nhap cho debt.pay
    rr = rq("GET", "/import-receipts", std); T("M3-COST-09-debtpay", rr.code == 200, "debt.pay xem phieu (co don gia nhap theo roadmap muc 3)", rr.short(60))


# ---------------------------------------------------------------- EXP
def g_exp():
    s = SUP
    p = mkprod(adm, track_expiry=True)
    r = rcpt(adm, s, [line(p, 1, 1000)]); expect("M3-EXP-01", r, 422, "IMPORT_BATCH_REQUIRED", "thieu batch_code va han (AC-3)", extra=(r.details or {}).get("line_no") == 1)
    r = rcpt(adm, s, [line(p, 1, 1000, "L1")]); expect("M3-EXP-02", r, 422, "IMPORT_BATCH_REQUIRED", "co lo thieu han")
    r = rcpt(adm, s, [line(p, 1, 1000, None, dstr(60))]); expect("M3-EXP-02b", r, 422, "IMPORT_BATCH_REQUIRED", "co han thieu lo")
    r = rcpt(adm, s, [line(p, 1, 1000, "  ", dstr(60))]); expect("M3-EXP-02c", r, 422, "IMPORT_BATCH_REQUIRED", "lo chi khoang trang")
    r = rcpt(adm, s, [line(p, 1, 1000, "L1", dstr(-1))]); expect("M3-EXP-03", r, 422, "IMPORT_BATCH_REQUIRED", "han hom qua (khong o qua khu)")
    T("M3-EXP-03b", stock(adm, p) == 0 and len(batches(adm, p)) == 0, "bi tu choi: khong tao ton, khong tao lo")
    r = rcpt(adm, s, [line(p, 1, 1000, "LHN", dstr(0))]); expect("M3-EXP-04", r, 201, None, "han = hom nay (bien, khong o qua khu)")
    p5 = mkprod(adm, track_expiry=True)
    r = rcpt(adm, s, [line(p5, 10, 1000, "A1", dstr(90))], paid=0)
    b = batches(adm, p5)
    T("M3-EXP-05", r.code == 201 and len(b) == 1 and b[0]["batch_code"] == "A1" and b[0]["expiry_date"] == dstr(90) and b[0]["quantity"] == "10.000" and stock(adm, p5) == 10,
      "co lo: InventoryBatch dung han, tong lo = ton (AC-3)", str(b)[:200])
    r = rcpt(adm, s, [line(p5, 5, 1000, "A1", dstr(90))])
    b = batches(adm, p5)
    T("M3-EXP-06", r.code == 201 and len(b) == 1 and b[0]["quantity"] == "15.000" and stock(adm, p5) == 15, "nhap lai cung lo: cong don vao lo (M3-R2)", str(b)[:200])
    r = rcpt(adm, s, [line(p5, 5, 1000, "A1", dstr(91))]); expect("M3-EXP-07", r, 422, "IMPORT_BATCH_EXPIRY_MISMATCH", "cung lo khac han (lo con ton)")
    r = rcpt(adm, s, [line(p5, 5, 1000, "B1", dstr(30)), line(p5, 7, 1000, "B2", dstr(40))])
    b = batches(adm, p5)
    T("M3-EXP-08", r.code == 201 and len(b) == 3 and sum(Decimal(x["quantity"]) for x in b) == stock(adm, p5) == 27, "hai lo trong 1 phieu: tong lo = ton = 27", str([(x['batch_code'], x['quantity']) for x in b]))
    pn = mkprod(adm)
    r = rcpt(adm, s, [line(pn, 3, 1000, "Z9", dstr(30))])
    d = rq("GET", f"/import-receipts/{r['id']}", adm)
    OBS("M3-EXP-09", "SP khong trackExpiry kem batch_code/expiry: bo qua (khong tao lo)", f"HTTP {r.code}; batch_id={d['lines'][0]['batch_id'] if d.code==200 else None}; so lo SP={len(batches(adm, pn))}")
    p10 = mkprod(adm, track_expiry=True)
    rcpt(adm, s, [line(p10, 1, 1, "  L9  ", dstr(30))])
    T("M3-EXP-10", [x["batch_code"] for x in batches(adm, p10)] == ["L9"], "so lo duoc trim", str([x["batch_code"] for x in batches(adm, p10)]))
    p11 = mkprod(adm, track_expiry=True)
    expect("M3-EXP-11a", rcpt(adm, s, [line(p11, 1, 1, "x" * 100, dstr(30))]), 201, None, "so lo 100 ky tu")
    expect("M3-EXP-11b", rcpt(adm, s, [line(p11, 1, 1, "x" * 101, dstr(30))]), 400, "VALIDATION_FAILED", "so lo 101 ky tu")
    p13 = mkprod(adm, track_expiry=True)
    r = rcpt(adm, s, [line(p13, 1, 1, "M1", dstr(30)), line(p13, 1, 1, "M1", dstr(31))])
    expect("M3-EXP-13", r, 422, "IMPORT_BATCH_EXPIRY_MISMATCH", "2 dong cung lo khac han trong 1 phieu", extra=(r.details or {}).get("line_no") == 2)
    p14 = mkprod(adm, track_expiry=True)
    r1 = rcpt(adm, s, [line(p14, 1, 1, "lot-a", dstr(30))]); r2 = rcpt(adm, s, [line(p14, 1, 1, "LOT-A", dstr(31))])
    OBS("M3-EXP-14", "so lo phan biet hoa/thuong? (lot-a vs LOT-A, khac han)", f"lan1 {r1.code}, lan2 {r2.code} err={r2.err}; so lo {len(batches(adm, p14))}")
    p15 = mkprod(adm, track_expiry=True)
    r = rcpt(adm, s, [line(p15, 1, 1, "FAR", "9999-12-31")]); OBS("M3-EXP-15", "han dung 9999-12-31", f"HTTP {r.code} {r.err}")
    T("M3-EXP-15b", r.code != 500, "han dung xa khong gay 500", f"HTTP {r.code}")
    r = rcpt(adm, s, [line(p15, 1, 1, "BADD", "2027-02-30")]); expect("M3-EXP-15c", r, 400, "VALIDATION_FAILED", "ngay 2027-02-30 khong ton tai")
    # lo da het (ton 0) nhan han moi: can ban het lo -> dung huy phieu: nhap roi huy, nhap lai cung lo han khac
    p16 = mkprod(adm, track_expiry=True)
    ra = rcpt(adm, s, [line(p16, 5, 100, "R1", dstr(30))]); rq("POST", f"/import-receipts/{ra['id']}/cancel", adm, {"reason": "qa lo rong"})
    rb = rcpt(adm, s, [line(p16, 5, 100, "R1", dstr(45))]); b = batches(adm, p16)
    T("M3-EXP-16", rb.code == 201 and [x["expiry_date"] for x in b if x["batch_code"] == "R1"] == [dstr(45)], "lo rong (sau huy) nhan han moi", str(b)[:200])
    rq("POST", f"/import-receipts/{rb['id']}/cancel", adm, {"reason": "qa lo rong 2"})
    d = rq("GET", f"/import-receipts/{ra['id']}", adm)
    T("M3-EXP-16b", d["lines"][0]["expiry_date"] == dstr(30), "phieu cu giu han dung cua chinh no sau khi lo doi han", d["lines"][0]["expiry_date"])
    # huy: lo ton tai, san pham trackExpiry
    p17 = mkprod(adm, track_expiry=True)
    r = rcpt(adm, s, [line(p17, 4, 100, "C1", dstr(30)), line(p17, 6, 100, "C2", dstr(60))])
    rc = rq("POST", f"/import-receipts/{r['id']}/cancel", adm, {"reason": "qa huy lo"})
    b = batches(adm, p17)
    T("M3-EXP-17", rc.code == 200 and stock(adm, p17) == 0 and sum(Decimal(x["quantity"]) for x in b) == 0, "huy phieu 2 lo: ton lo ve 0, ton SP 0", str([(x['batch_code'], x['quantity']) for x in b]))


# ---------------------------------------------------------------- STA
def pos_sell(tok, pid, qty, acct, price=150_000):
    pay_id = u7()
    total = int(Decimal(str(qty)) * price)
    return rq("POST", "/pos/checkout", tok, {"id": u7(), "items": [{"product_id": pid, "quantity": str(qty)}],
              "payments": [{"id": pay_id, "method": "CASH", "account_id": acct, "amount": total}]})


def g_sta():
    s = mksup(adm, uniq("STA ")); c = mkacct(adm, uniq("STA ket "), 2_000_000)
    p = mkprod(adm, purchase_price=5000)
    d0 = sup_debt(adm, s); b0 = bal(adm, c); avg0 = avg(adm, p)
    r = rcpt(adm, s, [line(p, 10, 100_000)], paid=400_000, acct=c)
    T("M3-STA-00", sup_debt(adm, s) == d0 + 600_000 and bal(adm, c) == b0 - 400_000, "tien de: no +600k, ket -400k")
    rc = rq("POST", f"/import-receipts/{r['id']}/cancel", adm, {"reason": "nhap nham"})
    T("M3-STA-01a", rc.code == 200 and rc["status"] == "CANCELLED" and rc["cancel_reason"] == "nhap nham" and rc["cancelled_by"] and rc["debt_status"] == "CANCELLED"
      and rc["debt_remain_amount"] == 0, "AC-5: huy -> CANCELLED, ly do, nguoi huy, khoan no CANCELLED", rc.short(300))
    T("M3-STA-01b", stock(adm, p) == 0 and bal(adm, c) == b0 and sup_debt(adm, s) == d0, "AC-5: ton, ket, no NCC tro ve nhu truoc phieu", f"ton {stock(adm,p)} ket {bal(adm,c)} no {sup_debt(adm,s)}")
    T("M3-STA-01c", avg(adm, p) == avg0 and prod(adm, p)["purchase_price"] == 5000, f"gia von ve {avg0}, purchasePrice ve 5000 (nhu truoc phieu)", f"avg {avg(adm,p)} pp {prod(adm,p)['purchase_price']}")
    mv = moves(adm, p)
    T("M3-STA-01d", sorted(m["movement_type"] for m in mv) == ["IMPORT_CANCEL_OUT", "IMPORT_IN"] and sum(Decimal(m["quantity"]) for m in mv) == 0,
      "so kho co IMPORT_IN va IMPORT_CANCEL_OUT doi ung", str([m["movement_type"] for m in mv]))
    tx = [t for t in txns(adm, c) if t["ref_id"] == r["id"]]
    T("M3-STA-01e", sorted(t["txn_type"] for t in tx) == ["IMPORT_CANCEL_REFUND", "IMPORT_PAYMENT"] and sum(t["signed_amount"] for t in tx) == 0, "so cai co dong hoan tien doi ung", str([t['txn_type'] for t in tx]))
    d = rq("GET", f"/import-receipts/{r['id']}", adm); T("M3-STA-01f", d["debt"]["status"] == "CANCELLED", "chi tiet: khoan no CANCELLED", d.short(80))
    expect("M3-STA-02", rq("POST", f"/import-receipts/{r['id']}/cancel", adm, {"reason": "lan 2"}), 409, "STATE_CONFLICT", "huy phieu da huy")
    T("M3-STA-02b", stock(adm, p) == 0 and bal(adm, c) == b0, "huy lan 2 khong hoan tien/ton lan nua")
    # 03 tra no mot phan -> khong huy
    r3 = rcpt(adm, s, [line(p, 10, 1000)], paid=0, acct=None)
    pay = rq("POST", f"/supplier-debts/{r3['supplier_debt_id']}/payments", adm, {"id": u7(), "amount": 1, "account_id": c})
    T("M3-STA-03a", pay.code == 201, "tien de: tra no 1 dong", pay.short(100))
    st0, b1, d1 = stock(adm, p), bal(adm, c), sup_debt(adm, s)
    expect("M3-STA-03", rq("POST", f"/import-receipts/{r3['id']}/cancel", adm, {"reason": "x"}), 422, "IMPORT_CANNOT_CANCEL", "huy sau khi tra no 1 dong",
           extra=True)
    x = rq("POST", f"/import-receipts/{r3['id']}/cancel", adm, {"reason": "x"})
    T("M3-STA-03b", (x.details or {}).get("reason") == "DEBT_PAID" and stock(adm, p) == st0 and bal(adm, c) == b1 and sup_debt(adm, s) == d1, "reason=DEBT_PAID, khong doi ton/ket/no", str(x.details))
    # 04 da ban
    p4 = mkprod(adm, selling_price=150_000)
    r4 = rcpt(adm, s, [line(p4, 10, 100_000)], paid=0)
    sale = pos_sell(adm, p4, 1, c)
    T("M3-STA-04a", sale.code == 201, "tien de: ban 1 qua POS", sale.short(150))
    x = rq("POST", f"/import-receipts/{r4['id']}/cancel", adm, {"reason": "x"})
    T("M3-STA-04", x.code == 422 and x.err == "IMPORT_CANNOT_CANCEL" and (x.details or {}).get("reason") == "STOCK_CONSUMED", "huy sau khi ban 1 (hang khong theo lo): STOCK_CONSUMED", x.short(200))
    T("M3-STA-04b", stock(adm, p4) == 9, "ton giu 9", str(stock(adm, p4)))
    # 05 ly do rong
    r5 = rcpt(adm, s, [line(mkprod(adm), 1, 100)])
    expect("M3-STA-05a", rq("POST", f"/import-receipts/{r5['id']}/cancel", adm, {"reason": ""}), 400, "VALIDATION_FAILED", "ly do rong")
    expect("M3-STA-05b", rq("POST", f"/import-receipts/{r5['id']}/cancel", adm, {"reason": "   "}), 400, "VALIDATION_FAILED", "ly do khoang trang")
    expect("M3-STA-05c", rq("POST", f"/import-receipts/{r5['id']}/cancel", adm, {}), 400, "VALIDATION_FAILED", "khong gui ly do")
    expect("M3-STA-05d", rq("POST", f"/import-receipts/{r5['id']}/cancel", adm, {"reason": "x" * 501}), 400, "VALIDATION_FAILED", "ly do 501 ky tu")
    # 06 tra du
    b6 = bal(adm, c); r6 = rcpt(adm, s, [line(mkprod(adm), 4, 1000)], paid=4000, acct=c)
    x = rq("POST", f"/import-receipts/{r6['id']}/cancel", adm, {"reason": "tra du"})
    T("M3-STA-06", x.code == 200 and bal(adm, c) == b6 and x["debt_status"] is None, "phieu tra du: huy hoan tien day du, khong co no", x.short(150))
    # 07 co phieu nhap sau cung san pham
    p7 = mkprod(adm); ra = rcpt(adm, s, [line(p7, 10, 100_000)]); rb = rcpt(adm, s, [line(p7, 10, 120_000)])
    T("M3-STA-07a", avg(adm, p7) == 110_000, "tien de: gia von 110.000", str(avg(adm, p7)))
    x = rq("POST", f"/import-receipts/{ra['id']}/cancel", adm, {"reason": "huy phieu dau"})
    T("M3-STA-07b", x.code == 200 and stock(adm, p7) == 10 and avg(adm, p7) == 120_000 and prod(adm, p7)["purchase_price"] == 120_000,
      "huy phieu truoc, con phieu sau: ton 10, gia von 120.000 (nhu chua co phieu dau)", f"{x.code} ton {stock(adm,p7)} avg {avg(adm,p7)}")
    x = rq("POST", f"/import-receipts/{rb['id']}/cancel", adm, {"reason": "huy not"})
    T("M3-STA-07c", x.code == 200 and stock(adm, p7) == 0 and avg(adm, p7) == 0, "huy not phieu sau: ton 0, gia von ve 0", f"avg {avg(adm,p7)}")
    # 08 ton khong theo lo: nhap A(10), ban 4, nhap B(10) -> huy A (CAN DUYET), huy B
    p8 = mkprod(adm, selling_price=150_000)
    ra = rcpt(adm, s, [line(p8, 10, 100)]); pos_sell(adm, p8, 4, c); rb = rcpt(adm, s, [line(p8, 10, 200)])
    x = rq("POST", f"/import-receipts/{ra['id']}/cancel", adm, {"reason": "huy A"})
    T("M3-STA-08", x.code == 422 and (x.details or {}).get("reason") == "STOCK_CONSUMED", "hang khong theo lo, da ban sau phieu A, ton hien tai (16) >= so nhap (10): van chan (theo thu tu so kho)", x.short(200))
    OBS("M3-STA-08o", "[CAN DUYET] ton hien tai >= so nhap nhung da ban: code chan; dac ta M3 muc 11 mo ngo", x.short(120))
    x = rq("POST", f"/import-receipts/{rb['id']}/cancel", adm, {"reason": "huy B"})
    T("M3-STA-09", x.code == 200 and stock(adm, p8) == 6, "huy phieu B (khong xuat sau no): duoc; ton 6", f"{x.code} {stock(adm, p8)} avg {avg(adm, p8)}")
    T("M3-STA-09b", avg(adm, p8) == 100, "gia von sau huy B tro lai 100 (chua tinh phieu B)", str(avg(adm, p8)))
    # 10 tai khoan da dong
    bk = mkacct(adm, uniq("STA bank "), 100_000, "BANK")
    r10 = rcpt(adm, s, [line(mkprod(adm), 1, 100_000)], paid=100_000, acct=bk)
    rq("POST", f"/accounts/{bk}/close", adm)
    x = rq("POST", f"/import-receipts/{r10['id']}/cancel", adm, {"reason": "x"})
    T("M3-STA-10", x.code == 422 and (x.details or {}).get("reason") == "ACCOUNT_CLOSED", "tai khoan chi da CLOSED (so du 0): chan huy, ACCOUNT_CLOSED", x.short(160))
    # 11 xoa NCC sau khi huy het phieu va het no: da test (SUP-13). Cancel can SUP currentDebt dung
    s11 = mksup(adm, uniq("STA11 ")); rA = rcpt(adm, s11, [line(mkprod(adm), 1, 700)]); rB = rcpt(adm, s11, [line(mkprod(adm), 1, 300)])
    rq("POST", f"/import-receipts/{rA['id']}/cancel", adm, {"reason": "A"})
    T("M3-STA-11", sup_debt(adm, s11) == 300, "huy 1 trong 2 phieu: currentDebt giam dung (1000 -> 300)", str(sup_debt(adm, s11)))
    # 12 trackExpiry chuyen doi sau khi nhap
    p12 = mkprod(adm); r12 = rcpt(adm, s, [line(p12, 2, 100)])
    up = rq("PATCH", f"/products/{p12}", adm, {"track_expiry": True})
    if up.code == 200:
        x = rq("POST", f"/import-receipts/{r12['id']}/cancel", adm, {"reason": "x"})
        T("M3-STA-12", x.code == 422 and (x.details or {}).get("reason") == "TRACK_EXPIRY_CHANGED", "SP doi sang trackExpiry sau khi nhap: huy bi chan", x.short(150))
    else:
        OBS("M3-STA-12", "khong bat duoc trackExpiry khi con ton (M2 chan)", up.short(120))
    # 13 huy khi lo bi ban (FEFO)
    p13 = mkprod(adm, track_expiry=True, selling_price=150_000)
    r13 = rcpt(adm, s, [line(p13, 5, 100, "F1", dstr(30))]); pos_sell(adm, p13, 1, c)
    x = rq("POST", f"/import-receipts/{r13['id']}/cancel", adm, {"reason": "x"})
    T("M3-STA-13", x.code == 422 and (x.details or {}).get("reason") == "STOCK_CONSUMED", "hang co lo da ban 1: STOCK_CONSUMED", x.short(150))
    # 14 phieu khac cua hang
    expect("M3-STA-14", rq("POST", f"/import-receipts/{r5['id']}/cancel", bad, {"reason": "x"}), 404, "NOT_FOUND", "huy phieu cua cua hang khac")
    expect("M3-STA-15", rq("POST", f"/import-receipts/{u7()}/cancel", adm, {"reason": "x"}), 404, "NOT_FOUND", "huy phieu khong ton tai")
    # 16 sau khi huy, tao lai bang id moi duoc, id cu tra phieu CANCELLED
    p16 = mkprod(adm); r16 = rcpt(adm, s, [line(p16, 3, 100)]); rq("POST", f"/import-receipts/{r16['id']}/cancel", adm, {"reason": "lap lai"})
    r16b = rcpt(adm, s, [line(p16, 3, 100)])
    T("M3-STA-16", r16b.code == 201 and stock(adm, p16) == 3, "lap lai sau khi huy bang id moi", r16b.short(80))
    # 17 xoa SP da nhap (ton 0 sau huy) -> co the xoa? bao toan so kho
    p17 = mkprod(adm); r17 = rcpt(adm, s, [line(p17, 3, 100)]); rq("POST", f"/import-receipts/{r17['id']}/cancel", adm, {"reason": "x"})
    rd = rq("DELETE", f"/products/{p17}", adm); OBS("M3-STA-17", "xoa mem SP da co phieu nhap (ton 0 sau huy)", f"HTTP {rd.code} {rd.err}")
    # huy khi san pham trong phieu da xoa
    p18 = mkprod(adm); r18 = rcpt(adm, s, [line(p18, 3, 100)]); dl = rq("DELETE", f"/products/{p18}", adm)
    T("M3-STA-18", dl.code != 204 and stock(adm, p18) == 3, "xoa SP con ton sau khi nhap bi chan (SP khong bi xoa khi ton > 0)", f"DELETE HTTP {dl.code} {dl.err}")


# ---------------------------------------------------------------- PRM
def g_prm():
    s = mksup(adm, uniq("PRM ")); p = mkprod(adm)
    actors = [("anon", None), ("ADMIN", adm), ("MANAGER", mgr), ("STAFF-none", stn), ("STAFF-import.create", stu), ("STAFF-debt.pay", std)]
    write_ok = {"ADMIN", "MANAGER", "STAFF-import.create"}
    read_ok = write_ok | {"STAFF-debt.pay"}
    r0 = rcpt(adm, s, [line(p, 5, 100)])
    rid = r0["id"]
    def chk(tid, ep, fn, okset, okcodes):
        for nm, tk in actors:
            x = fn(tk)
            if nm == "anon":
                T(f"{tid}-{nm}", x.code == 401, f"{ep}: khong token -> 401", f"HTTP {x.code}")
            elif nm in okset:
                T(f"{tid}-{nm}", x.code in okcodes, f"{ep}: {nm} duoc phep", f"HTTP {x.code} {x.err}")
            else:
                T(f"{tid}-{nm}", x.code == 403 and x.err == "PERMISSION_DENIED", f"{ep}: {nm} bi tu choi 403 PERMISSION_DENIED", f"HTTP {x.code} {x.err}")
    chk("M3-PRM-01", "GET /suppliers", lambda t: rq("GET", "/suppliers", t), read_ok, (200,))
    chk("M3-PRM-02", "POST /suppliers", lambda t: rq("POST", "/suppliers", t, {"name": uniq("PRM sup ")}), write_ok, (201,))
    chk("M3-PRM-03", "GET /suppliers/{id}", lambda t: rq("GET", f"/suppliers/{s}", t), read_ok, (200,))
    chk("M3-PRM-04", "PATCH /suppliers/{id}", lambda t: rq("PATCH", f"/suppliers/{s}", t, {"note": "prm"}), write_ok, (200,))
    chk("M3-PRM-05", "DELETE /suppliers/{id}", lambda t: rq("DELETE", f"/suppliers/{mksup(adm, uniq('PRM del '))}", t), write_ok, (204,))
    chk("M3-PRM-06", "GET /import-receipts", lambda t: rq("GET", "/import-receipts", t), read_ok, (200,))
    chk("M3-PRM-07", "POST /import-receipts", lambda t: rcpt(t, s, [line(p, 1, 100)]) if t else rq("POST", "/import-receipts", None, {"id": u7(), "supplier_id": s, "lines": [line(p, 1, 100)], "paid_amount": 0}), write_ok, (201,))
    chk("M3-PRM-08", "GET /import-receipts/{id}", lambda t: rq("GET", f"/import-receipts/{rid}", t), read_ok, (200,))
    def cancel_with(t):
        rr = rcpt(adm, s, [line(mkprod(adm), 1, 100)])
        return rq("POST", f"/import-receipts/{rr['id']}/cancel", t, {"reason": "prm"})
    chk("M3-PRM-09", "POST /import-receipts/{id}/cancel", cancel_with, write_ok, (200,))
    # STAFF khong quyen khong tao duoc du la phieu hop le: khong sinh ban ghi
    n0 = len(rq("GET", "/import-receipts", adm, params={"limit": 200})["items"])
    rcpt(stn, s, [line(p, 1, 100)]); rcpt(std, s, [line(p, 1, 100)])
    n1 = len(rq("GET", "/import-receipts", adm, params={"limit": 200})["items"])
    T("M3-PRM-10", n1 == n0, "request bi 403 khong tao phieu", f"{n0}->{n1}")
    # AC-7 STAFF uy quyen tao duoc, tru tien dung tai khoan
    cu = mkacct(adm, uniq("PRM ket "), 100_000)
    x = rcpt(stu, s, [line(p, 1, 50_000)], paid=50_000, acct=cu)
    T("M3-PRM-11", x.code == 201 and bal(adm, cu) == 50_000, "AC-7: STAFF uy quyen tao phieu co tra ngay", x.short(100))
    # created_by la nguoi lap
    T("M3-PRM-12", x["created_by"] is not None, "created_by ghi nguoi lap", str(x["created_by"]))
    # STAFF debt.pay chi xem: gia nhap trong phieu
    d = rq("GET", f"/import-receipts/{rid}", std); T("M3-PRM-13", d.code == 200 and "unit_price" in d["lines"][0], "debt.pay xem duoc don gia nhap trong chi tiet phieu (theo roadmap muc 3)", d.short(60))
    # thu co: STAFF uy quyen bi thu co import.create -> token cu 401, dang nhap lai 403
    t2 = mkuser(adm, "STAFF", "stu2", grant=["import.create"])
    uid = t2["id"]
    x = rcpt(t2["tok"], s, [line(p, 1, 100)]); T("M3-PRM-14a", x.code == 201, "uy quyen xong: tao duoc", x.short(60))
    rv = rq("PATCH", f"/users/{uid}", adm, {"permissions": {"grant": [], "revoke": []}})
    x = rcpt(t2["tok"], s, [line(p, 1, 100)]); T("M3-PRM-14b", x.code in (401, 403), "sau khi thu co: token cu khong tao duoc phieu", f"HTTP {x.code} {x.err}")
    lg = rq("POST", "/auth/login", None, {"email": t2["email"], "password": PW + "z"})
    x = rcpt(lg["access_token"], s, [line(p, 1, 100)]); expect("M3-PRM-14c", x, 403, "PERMISSION_DENIED", "dang nhap lai sau thu co: 403")
    # MANAGER bi revoke import.create
    t3 = mkuser(adm, "MANAGER", "mgr3", revoke=["import.create"])
    x = rcpt(t3["tok"], s, [line(p, 1, 100)]); expect("M3-PRM-15", x, 403, "PERMISSION_DENIED", "MANAGER bi thu import.create")


# ---------------------------------------------------------------- ISO
def g_iso():
    sB = mksup(bad); pB = mkprod(bad); aB = mkacct(bad, uniq("ISO B "), 10_000_000)
    rB = rcpt(bad, sB, [line(pB, 1, 1000)], paid=1000, acct=aB)
    expect("M3-ISO-01", rq("GET", f"/suppliers/{sB}", adm), 404, "NOT_FOUND", "A doc NCC cua B")
    expect("M3-ISO-02", rq("PATCH", f"/suppliers/{sB}", adm, {"name": "hack"}), 404, "NOT_FOUND", "A sua NCC cua B")
    expect("M3-ISO-03", rq("DELETE", f"/suppliers/{sB}", adm), 404, "NOT_FOUND", "A xoa NCC cua B")
    expect("M3-ISO-04", rq("GET", f"/import-receipts/{rB['id']}", adm), 404, "NOT_FOUND", "A doc phieu cua B")
    expect("M3-ISO-05", rq("POST", f"/import-receipts/{rB['id']}/cancel", adm, {"reason": "x"}), 404, "NOT_FOUND", "A huy phieu cua B")
    expect("M3-ISO-06", rcpt(adm, sB, [line(mkprod(adm), 1, 1)]), 404, "NOT_FOUND", "A lap phieu voi NCC cua B")
    expect("M3-ISO-07", rcpt(adm, SUP, [line(pB, 1, 1)]), 422, "IMPORT_LINE_INVALID_PRODUCT", "A nhap san pham cua B")
    expect("M3-ISO-08", rcpt(adm, SUP, [line(mkprod(adm), 1, 1)], paid=1, acct=aB), 404, "NOT_FOUND", "A tra bang tai khoan cua B")
    ids = [i["id"] for i in rq("GET", "/import-receipts", adm, params={"limit": 200})["items"]]
    T("M3-ISO-09", rB["id"] not in ids, "danh sach A khong chua phieu cua B")
    ids = [i["id"] for i in rq("GET", "/suppliers", adm, params={"limit": 200})["items"]]
    T("M3-ISO-10", sB not in ids, "danh sach NCC cua A khong chua NCC cua B")
    x = rq("GET", "/import-receipts", adm, params={"supplier_id": sB})
    expect("M3-ISO-11", x, 200, None, "loc phieu theo NCC cua B: rong, khong loi", extra=len(x["items"]) == 0)
    T("M3-ISO-12", bal(bad, aB) == 10_000_000 - 1000, "tai khoan B khong bi A tru tien", str(bal(bad, aB)))
    # ma phieu rieng theo cua hang: B cung PN000001
    T("M3-ISO-13", rB["receipt_code"] == "PN000001", "so phieu tinh rieng theo cua hang (B bat dau PN000001)", rB["receipt_code"])


# ---------------------------------------------------------------- IDM
def g_idm():
    s = SUP; c = mkacct(adm, uniq("IDM "), 1_000_000); p = mkprod(adm)
    rid = u7()
    body = [line(p, 5, 1000)]
    r1 = rcpt(adm, s, body, paid=2000, acct=c, rid=rid)
    b1, st1, d1 = bal(adm, c), stock(adm, p), sup_debt(adm, s)
    r2 = rcpt(adm, s, body, paid=2000, acct=c, rid=rid)
    T("M3-IDM-01a", r1.code == 201 and r2.code == 200 and r1["id"] == r2["id"] == rid and r1["receipt_code"] == r2["receipt_code"],
      "cung id cung noi dung: lan 2 HTTP 200, tra phieu cu (AC-6)", f"{r1.code}/{r2.code}")
    T("M3-IDM-01b", bal(adm, c) == b1 and stock(adm, p) == st1 == 5 and sup_debt(adm, s) == d1, "khong ghi lai: ket, ton, no khong doi")
    n = len([i for i in rq("GET", "/import-receipts", adm, params={"limit": 200})["items"] if i["id"] == rid])
    T("M3-IDM-01c", n == 1 and len([t for t in txns(adm, c) if t["ref_id"] == rid]) == 1 and len([m for m in moves(adm, p) if m["ref_id"] == rid]) == 1, "dung 1 phieu, 1 dong so cai, 1 dong so kho")
    r3 = rcpt(adm, s, [line(p, 6, 1000)], paid=2000, acct=c, rid=rid)
    expect("M3-IDM-02", r3, 409, "DUPLICATE_REQUEST", "cung id khac so luong")
    r3 = rcpt(adm, s, body, paid=2001, acct=c, rid=rid); expect("M3-IDM-02b", r3, 409, "DUPLICATE_REQUEST", "cung id khac tra ngay")
    r3 = rcpt(adm, s, body, paid=2000, acct=c, rid=rid, note="doi ghi chu"); expect("M3-IDM-02c", r3, 409, "DUPLICATE_REQUEST", "cung id khac ghi chu")
    r3 = rcpt(adm, mksup(adm), body, paid=2000, acct=c, rid=rid); expect("M3-IDM-02d", r3, 409, "DUPLICATE_REQUEST", "cung id khac NCC")
    T("M3-IDM-02e", stock(adm, p) == 5 and bal(adm, c) == b1, "cac lan 409 khong doi ton/ket")
    # cua hang khac
    pB = mkprod(bad); sB = mksup(bad)
    r4 = rcpt(bad, sB, [line(pB, 5, 1000)], rid=rid)
    OBS("M3-IDM-03a", "cung id (da dung o cua hang A) tai cua hang B, noi dung khac", f"HTTP {r4.code} err={r4.err}; PK toan he thong, tra 409 DUPLICATE_REQUEST (khong lo noi dung)")
    T("M3-IDM-03b", r4.code == 409 and r4.err == "DUPLICATE_REQUEST" and len([i for i in rq("GET", "/import-receipts", bad)["items"] if i["id"] == rid]) == 0, "B khong tao duoc phieu, khong nhin thay phieu cua A", r4.short(120))
    r4b = rq("GET", f"/import-receipts/{rid}", bad); expect("M3-IDM-03c", r4b, 404, "NOT_FOUND", "B doc phieu id cua A: 404")
    # uuid4, khong phai v7
    r5 = rq("POST", "/import-receipts", adm, {"id": str(uuid.uuid4()), "supplier_id": s, "lines": [line(p, 1, 1)], "paid_amount": 0})
    expect("M3-IDM-04", r5, 400, "VALIDATION_FAILED", "id khong phai UUIDv7")
    r5 = rq("POST", "/import-receipts", adm, {"supplier_id": s, "lines": [line(p, 1, 1)], "paid_amount": 0}); expect("M3-IDM-04b", r5, 400, "VALIDATION_FAILED", "thieu id")
    # sau khi huy
    rid6 = u7(); p6 = mkprod(adm)
    ra = rcpt(adm, s, [line(p6, 3, 100)], rid=rid6)
    rq("POST", f"/import-receipts/{rid6}/cancel", adm, {"reason": "x"})
    rb = rcpt(adm, s, [line(p6, 3, 100)], rid=rid6)
    T("M3-IDM-05", rb.code == 200 and rb["status"] == "CANCELLED" and stock(adm, p6) == 0, "gui lai id da huy: tra phieu CANCELLED, khong nhap lai", rb.short(120))
    # bi tu choi roi sua noi dung gui lai cung id
    rid7 = u7(); a_lo = mkacct(adm, uniq("IDM thieu "), 100)
    r7 = rcpt(adm, s, [line(p, 1, 1000)], paid=1000, acct=a_lo, rid=rid7); expect("M3-IDM-06a", r7, 422, "ACCOUNT_BALANCE_INSUFFICIENT", "lan 1 bi tu choi")
    r7b = rcpt(adm, s, [line(p, 1, 1000)], paid=0, rid=rid7)
    T("M3-IDM-06b", r7b.code == 201, "sua noi dung roi gui lai cung id sau khi bi tu choi: tao duoc (id chua bi dung)", r7b.short(100))
    # 08 so luong 10 vs 10.000 vs 10.0
    rid8 = u7(); p8 = mkprod(adm)
    ra = rcpt(adm, s, [line(p8, 10, 100)], rid=rid8); rb = rcpt(adm, s, [line(p8, "10.000", 100)], rid=rid8); rc = rcpt(adm, s, [line(p8, 10.0, 100)], rid=rid8)
    T("M3-IDM-08", ra.code == 201 and rb.code == 200 and rc.code == 200 and stock(adm, p8) == 10, "10 / '10.000' / 10.0 coi la cung noi dung", f"{ra.code},{rb.code},{rc.code}")
    # 09 doi thu tu dong
    rid9 = u7(); p9a = mkprod(adm); p9b = mkprod(adm)
    ra = rcpt(adm, s, [line(p9a, 1, 100), line(p9b, 1, 100)], rid=rid9); rb = rcpt(adm, s, [line(p9b, 1, 100), line(p9a, 1, 100)], rid=rid9)
    OBS("M3-IDM-09", "cung id, doi thu tu dong", f"lan 2 HTTP {rb.code} {rb.err} (dong co thu tu: 409 la hop ly)")
    # 10 import_time khong dat -> hash khong gom 'now' (gui lai sau 1 giay van 200)
    rid10 = u7(); p10 = mkprod(adm); ra = rcpt(adm, s, [line(p10, 2, 10)], rid=rid10); time.sleep(1.2); rb = rcpt(adm, s, [line(p10, 2, 10)], rid=rid10)
    T("M3-IDM-10", ra.code == 201 and rb.code == 200, "khong gui import_time: gui lai sau 1s van la replay (200)", f"{ra.code}/{rb.code}")
    # 11 gui lai bang user khac cung cua hang
    rid11 = u7(); p11 = mkprod(adm); ra = rcpt(adm, s, [line(p11, 2, 10)], rid=rid11); rb = rcpt(mgr, s, [line(p11, 2, 10)], rid=rid11)
    OBS("M3-IDM-11", "cung id cung noi dung nhung nguoi khac (MANAGER) gui lai", f"HTTP {rb.code}; created_by giu {ra['created_by'] == rb['created_by']}")


# ---------------------------------------------------------------- ERR
def g_err():
    s = SUP
    expect("M3-ERR-01", rcpt(adm, s, []), 400, "VALIDATION_FAILED", "phieu rong (0 dong)")
    expect("M3-ERR-03", rcpt(adm, u7(), [line(mkprod(adm), 1, 1)]), 404, "NOT_FOUND", "NCC khong ton tai")
    pd = mkprod(adm); rq("DELETE", f"/products/{pd}", adm)
    expect("M3-ERR-04", rcpt(adm, s, [line(pd, 1, 1)]), 422, "IMPORT_LINE_INVALID_PRODUCT", "san pham da xoa")
    ps = mkprod(adm, product_type="SERVICE"); r = rcpt(adm, s, [line(ps, 1, 1)])
    expect("M3-ERR-05", r, 422, "IMPORT_LINE_INVALID_PRODUCT", "SERVICE khong nhap kho", extra=True)
    pc1 = mkprod(adm); pc = mkprod(adm, product_type="COMBO", selling_price=300_000)
    rq("PUT", f"/products/{pc}/combo", adm, {"components": [{"product_id": pc1, "quantity": 1}]})
    expect("M3-ERR-06", rcpt(adm, s, [line(pc, 1, 1)]), 422, "IMPORT_LINE_INVALID_PRODUCT", "COMBO khong nhap kho")
    pst = mkprod(adm, business_status="STOP_SELLING"); r = rcpt(adm, s, [line(pst, 1, 1)])
    OBS("M3-ERR-07", "SP STOP_SELLING (ngung ban): nhap kho", f"HTTP {r.code} {r.err} (dac ta M3-R1 khong cam)")
    expect("M3-ERR-08", rcpt(adm, s, [line(mkprod(bad), 1, 1)]), 422, "IMPORT_LINE_INVALID_PRODUCT", "SP cua cua hang khac")
    r = rq("POST", "/import-receipts", adm, {"id": u7(), "supplier_id": s, "lines": [line(mkprod(adm), 1, 1)], "paid_amount": 0, "total_amount": 1})
    expect("M3-ERR-09", r, 400, "VALIDATION_FAILED", "truong thua total_amount (khong cho client tu gui tong)")
    r = rq("POST", "/import-receipts", adm, {"id": u7(), "supplier_id": s, "lines": [dict(line(mkprod(adm), 1, 1), amount=999)], "paid_amount": 0})
    expect("M3-ERR-09b", r, 400, "VALIDATION_FAILED", "truong thua amount trong dong")
    expect("M3-ERR-10a", rcpt(adm, s, [line(mkprod(adm), 1, 1)], note="n" * 1000), 201, None, "ghi chu 1000 ky tu")
    expect("M3-ERR-10b", rcpt(adm, s, [line(mkprod(adm), 1, 1)], note="n" * 1001), 400, "VALIDATION_FAILED", "ghi chu 1001 ky tu")
    r = rcpt(adm, s, [line(mkprod(adm), 1, 1)], note="Ghi chú tiếng Việt có dấu đ \U0001F600")
    d = rq("GET", f"/import-receipts/{r['id']}", adm)
    T("M3-ERR-10c", r.code == 201 and d["note"].startswith("Ghi chú"), "ghi chu tieng Viet/emoji luu nguyen", str(d["note"]))
    pz = mkprod(adm)
    expect("M3-ERR-11a", rcpt(adm, s, [line(pz, "0.001", 1)] * 201), 400, "VALIDATION_FAILED", "201 dong")
    r = rcpt(adm, s, [line(pz, "0.001", 1000)] * 200)
    T("M3-ERR-11b", r.code == 201 and stock(adm, pz) == Decimal("0.2"), "200 dong cung 1 SP: ton 0,2", r.short(100))
    r = rcpt(adm, s, [line(mkprod(adm), 1, 1)] * 0 + [{"product_id": "khong-uuid", "quantity": 1, "unit_price": 1}]); expect("M3-ERR-12", r, 400, "VALIDATION_FAILED", "product_id khong phai UUID")
    r = rq("POST", "/import-receipts", adm, None); expect("M3-ERR-13", r, 400, None, "body rong")
    r = C.post(B + "/import-receipts", headers={"Authorization": "Bearer " + adm, "Content-Type": "application/json"}, content="{khong json")
    T("M3-ERR-14", r.status_code in (400, 422), "body khong phai JSON", f"HTTP {r.status_code}")
    # tong phieu vuot gioi han
    r = rcpt(adm, s, [line(mkprod(adm), "1000000000", 9_999_999) , line(mkprod(adm), "1000000000", 9_999_999)])
    OBS("M3-ERR-15", "tong thanh tien > MAX_MONEY (2 dong ~1e16)", f"HTTP {r.code} {r.err}")
    T("M3-ERR-15b", r.code in (400, 422), "khong 500 khi tong qua lon", f"HTTP {r.code}")
    # ton vuot gioi han
    rec("M3-ERR-16", "SKIP", "ton sau nhap vuot MAX_STOCK_QUANTITY (~1e15): khong dat qua API (moi phieu toi da 200 x 1e9 = 2e11); nhanh nay phu bang test don vi neu co", "")
    # san pham chi co id sai kieu so
    r = rcpt(adm, s, [line(mkprod(adm), 1, 1)], account_id="khong-uuid"); expect("M3-ERR-17", r, 400, "VALIDATION_FAILED", "account_id khong phai UUID")
    r = rcpt(adm, s, [line(mkprod(adm), 1, 1)], paid=0, acct=u7()); OBS("M3-ERR-18", "paid=0 nhung gui account_id khong ton tai", f"HTTP {r.code} {r.err} (khong dung tai khoan -> bo qua)")
    # NCC INACTIVE va san pham loi: thu tu kiem tra
    r = rcpt(adm, u7(), []); OBS("M3-ERR-19", "NCC khong ton tai + phieu rong: uu tien loi nao", f"HTTP {r.code} {r.err}")
    # ky tu dac biet ten NCC SQL injection
    r = rq("POST", "/suppliers", adm, {"name": "x'; DROP TABLE suppliers;--"}); T("M3-ERR-20", r.code == 201 and r["name"].startswith("x'"), "ten NCC co ky tu SQL: luu nguyen, khong loi", r.short(80))
    CREATED.append(("supplier", "x'; DROP...", r["id"]))
    r = rq("GET", "/suppliers", adm, params={"q": "x'; DROP"}); T("M3-ERR-20b", r.code == 200 and len(r["items"]) >= 1, "tim q co dau nhay don", f"HTTP {r.code}")


# ---------------------------------------------------------------- CON
def par(fns):
    out = [None] * len(fns); ths = []
    def run(i, f):
        out[i] = f()
    for i, f in enumerate(fns):
        t = threading.Thread(target=run, args=(i, f)); ths.append(t)
    for t in ths: t.start()
    for t in ths: t.join()
    return out


def g_con():
    s = mksup(adm, uniq("CON "))
    p = mkprod(adm)
    out = par([lambda: rcpt(adm, s, [line(p, 10, 100)]), lambda: rcpt(adm, s, [line(p, 30, 200)])])
    T("M3-CON-01a", [o.code for o in out] == [201, 201] and stock(adm, p) == 40, "hai phieu song song cung SP: ca hai 201, ton 40", str([o.code for o in out]))
    T("M3-CON-01b", avg(adm, p) == 175, "gia von 175 (bat ke thu tu)", str(avg(adm, p)))
    mv = sorted(moves(adm, p), key=lambda m: m["occurred_at"])
    T("M3-CON-01c", [Decimal(m["balance_after"]) for m in mv] in ([Decimal(10), Decimal(40)], [Decimal(30), Decimal(40)]), "balance_after lien tuc", str([m["balance_after"] for m in mv]))
    T("M3-CON-01d", sup_debt(adm, s) == 1000 + 6000, "currentDebt = 7000", str(sup_debt(adm, s)))
    c = mkacct(adm, uniq("CON 1tr "), 1_000_000)
    out = par([lambda: rcpt(adm, s, [line(mkprod(adm), 1, 800_000)], paid=800_000, acct=c) for _ in range(2)])
    codes = sorted(o.code for o in out)
    T("M3-CON-02", codes == [201, 422] and bal(adm, c) == 200_000, "2 phieu cung tru 800k tu tai khoan 1tr: 1 thanh cong, 1 bi tu choi, so du 200k", f"{codes} bal {bal(adm, c)}")
    c2 = mkacct(adm, uniq("CON 1tr b "), 1_000_000)
    out = par([lambda: rcpt(adm, s, [line(mkprod(adm), 1, 300_000)], paid=300_000, acct=c2) for _ in range(6)])
    codes = sorted(o.code for o in out)
    T("M3-CON-03", codes.count(201) == 3 and codes.count(422) == 3 and bal(adm, c2) == 100_000, "6 phieu 300k song song tu tai khoan 1tr: dung 3 thanh cong, so du 100k", f"{codes} bal {bal(adm, c2)}")
    rid = u7(); pr = mkprod(adm)
    out = par([lambda: rcpt(adm, s, [line(pr, 5, 100)], rid=rid) for _ in range(6)])
    codes = sorted(o.code for o in out)
    T("M3-CON-04a", codes.count(201) == 1 and all(c_ in (200, 201) for c_ in codes) and stock(adm, pr) == 5, "6 request cung id song song: 1 x 201, con lai 200, ton 5", str(codes))
    n = len([i for i in rq("GET", "/import-receipts", adm, params={"limit": 200})["items"] if i["id"] == rid])
    T("M3-CON-04b", n == 1 and len([t for t in moves(adm, pr)]) == 1, "chi 1 phieu / 1 dong so kho", f"{n}")
    rr = rcpt(adm, s, [line(mkprod(adm), 1, 500)], paid=500, acct=c2) if False else None
    pq = mkprod(adm); rcp = rcpt(adm, s, [line(pq, 2, 1000)], paid=1000, acct=c)
    b0 = bal(adm, c)
    out = par([lambda: rq("POST", f"/import-receipts/{rcp['id']}/cancel", adm, {"reason": "song song"}) for _ in range(2)])
    codes = sorted(o.code for o in out)
    T("M3-CON-05", codes == [200, 409] and bal(adm, c) == b0 + 1000 and stock(adm, pq) == 0, "huy song song 2 lan: 1 x 200 + 1 x 409, hoan tien dung 1 lan", f"{codes} bal {b0}->{bal(adm, c)}")
    # huy va nhap cung luc cung SP
    ps = mkprod(adm); rp = rcpt(adm, s, [line(ps, 10, 100)])
    out = par([lambda: rq("POST", f"/import-receipts/{rp['id']}/cancel", adm, {"reason": "x"}), lambda: rcpt(adm, s, [line(ps, 5, 300)])])
    T("M3-CON-06", [o.code for o in out] == [200, 201] and stock(adm, ps) == 5 and avg(adm, ps) == 300, "huy + nhap cung SP song song: ca hai thanh cong, ton 5, gia von 300 (bat ke thu tu)", f"{[o.code for o in out]} ton {stock(adm, ps)} avg {avg(adm, ps)}")
    # delete NCC trong luc lap phieu
    sd = mksup(adm, uniq("CON del ")); pd2 = mkprod(adm)
    out = par([lambda: rq("DELETE", f"/suppliers/{sd}", adm), lambda: rcpt(adm, sd, [line(pd2, 1, 100)])])
    sdt = rq("GET", f"/suppliers/{sd}", adm)
    ok = not (out[0].code == 204 and out[1].code == 201)
    T("M3-CON-07", ok, "xoa NCC song song voi lap phieu: khong dong thoi ca hai thanh cong", f"del {out[0].code} / receipt {out[1].code} / NCC {sdt.code}")


for name, fn in [("SUP", g_sup), ("RCP", g_rcp), ("BVA", g_bva), ("DEC", g_dec), ("COST", g_cost), ("EXP", g_exp),
                 ("STA", g_sta), ("PRM", g_prm), ("ISO", g_iso), ("IDM", g_idm), ("ERR", g_err), ("CON", g_con)]:
    group(name, fn)

print("=== DONE ===")
tot = len(RESULTS)
print("TOTAL", tot, "PASS", sum(1 for x in RESULTS if "|PASS|" in x), "FAIL", sum(1 for x in RESULTS if "|FAIL|" in x), "OBS", sum(1 for x in RESULTS if "|OBS|" in x))
print("=== CREATED ===")
for c_ in CREATED:
    print("CREATED|" + "|".join(str(x) for x in c_))

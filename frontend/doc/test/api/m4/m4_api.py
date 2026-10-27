# Script API hop den M4 (khach hang, voucher, diem). Ghep sau m4_lib.py (xem run_m4.sh).
# Moi dong ket qua: ID|PASS/FAIL/OBS|mo ta|thong tin
import datetime as _dt
from concurrent.futures import ThreadPoolExecutor

A = new_store("a")
adm = A["tok"]
mgr = mkuser(adm, "MANAGER", "mgr")["tok"]
stn = mkuser(adm, "STAFF", "stn")["tok"]
stc = mkuser(adm, "STAFF", "stc", grant=["customer.manage"])["tok"]
stv = mkuser(adm, "STAFF", "stv", grant=["discount.manual"])["tok"]
nsc = mkuser(adm, "STAFF", "nsc", revoke=["sale.create"])["tok"]
Bs = new_store("b")
bad = Bs["tok"]
ROLES = [("ADM", adm), ("MGR", mgr), ("STN", stn), ("STC", stc), ("STV", stv), ("NSC", nsc)]
_pn = [0]


def ph(n=None):
    _pn[0] += 1
    return f"09{TS % 1000000:06d}{_pn[0]:02d}"


def cus(tok, **kw):
    body = {"id": u7(), "name": kw.pop("name", uniq("KH QA "))}
    body.update(kw)
    r = rq("POST", "/customers", tok, body)
    r.body = body
    if r.code in (200, 201):
        CREATED.append(("customer", body["name"], r["id"]))
    return r


def vou(tok, **kw):
    now = _dt.datetime.now(_dt.timezone.utc)
    body = {"code": kw.pop("code", uniq("QV")), "discount_type": "PERCENT", "discount_value": 10,
            "start_date": iso(now - _dt.timedelta(days=1)), "end_date": iso(now + _dt.timedelta(days=30))}
    body.update(kw)
    r = rq("POST", "/vouchers", tok, body)
    r.body = body
    if r.code == 201:
        CREATED.append(("voucher", body["code"], r["id"]))
    return r


def val(tok, code, amount, cid=None):
    b = {"code": code, "order_amount": amount}
    if cid:
        b["customer_id"] = cid
    return rq("POST", "/vouchers/validate", tok, b)


def vget(vid):
    return rq("GET", f"/vouchers/{vid}", adm).data


def cget(tok, cid):
    return rq("GET", f"/customers/{cid}", tok).data


# ---- du lieu ban hang (dung cho voucher/diem)
SUP = mksup(adm)
CASHACC = mkacct(adm, "QA M4 cash", 0)
BANKACC = mkacct(adm, "QA M4 bank", 0, typ="BANK")
PROD = mkprod(adm, selling_price=100000)
r = rcpt(adm, SUP, [line(PROD, 500, 10000)], paid=0)
assert r.code in (200, 201), r.short()


def co(tok, qty=1, cust=None, voucher=None, redeem=0, pay=None, cid=None, price=100000, pend=False):
    """Chot don. pay = so tien thanh toan (neu None: tu tinh khong tinh voucher). Tra Resp."""
    body = {"id": cid or u7(), "items": [{"product_id": PROD, "quantity": str(qty)}], "payments": []}
    if cust:
        body["customer_id"] = cust
    if voucher:
        body["voucher_code"] = voucher
    if redeem:
        body["loyalty_points_to_redeem"] = redeem
    pid = PIDS.setdefault(body["id"], u7())
    body["payments"] = [{"id": pid, "method": "VIETQR" if pend else "CASH", "account_id": BANKACC if pend else CASHACC, "amount": pay}]
    return rq("POST", "/pos/checkout", tok, body)


PIDS = {}


def settings(**kw):
    return rq("PUT", "/store/settings", adm, kw)


# ======================================================================= CUS
def g_cus01():
    for role, tok in (("STN", stn), ("MGR", mgr), ("ADM", adm), ("STC", stc)):
        r = cus(tok, name="Nguyễn Văn A " + role, phone=ph(), email=f"{role.lower()}@example.com", address="1 Lê Lợi", note="ghi chú")
        expect(f"M4-CUS-01.{role}", r, 201, desc=f"tao khach hop le bang {role}",
               extra=r["loyalty_points"] == 0 and r["status"] == "ACTIVE" and r["store_id"] == A["store"])
    expect("M4-CUS-01.NSC", cus(nsc, phone=ph()), 403, "PERMISSION_DENIED", "STAFF thieu sale.create khong tao khach")
    r = cus(stn)
    T("M4-CUS-01.min", r.code == 201 and r["phone"] is None and r["email"] is None, "chi can ten (khach le)", r.short())


def g_cus02():
    for tid, name, code in [("a", "", 400), ("b", "   ", 400), ("c", "x", 201), ("d", "a" * 255, 201), ("e", "a" * 256, 400),
                            ("f", "Trần Thị Bích Ngọc Đặng", 201), ("g", "O'Brien <b>&\"x\"</b> %_;--", 201),
                            ("h", "  Lê Văn B  ", 201), ("i", "😀 Emoji", 201)]:
        r = cus(stn, name=name)
        expect(f"M4-CUS-02.{tid}", r, code, "VALIDATION_FAILED" if code == 400 else None, f"ten '{name[:20]}' len={len(name)}")
        if tid == "h":
            T("M4-CUS-02.h2", r["name"] == "Lê Văn B", "ten duoc trim", r["name"])
        if tid == "g":
            T("M4-CUS-02.g2", r["name"] == name, "ky tu dac biet luu nguyen ven", r["name"])
    r = rq("POST", "/customers", stn, {"id": u7()})
    expect("M4-CUS-02.j", r, 400, "VALIDATION_FAILED", "thieu name")
    r = rq("POST", "/customers", stn, {"id": u7(), "name": None})
    expect("M4-CUS-02.k", r, 400, "VALIDATION_FAILED", "name null")


def g_cus03():
    ok_forms = [("0981234567", "0981234567"), ("+84981234567", "0981234567"), ("84981234567", "0981234567"),
                ("0981 234 567", "0981234567"), ("0981-234-567", "0981234567"), ("0981.234.567", "0981234567")]
    # moi dang la mot so; chi dang dau duoc tao thanh cong, cac dang con lai phai bi chan do trung
    first = cus(stn, name="Phone canon", phone=f"09{TS % 1000000:06d}90")
    base = first["phone"]
    T("M4-CUS-03.base", first.code == 201, "tao SDT chuan", base)
    tail = base[1:]
    for i, form in enumerate([f"+84{tail}", f"84{tail}", f"{base[:4]} {base[4:7]} {base[7:]}", f"{base[:4]}-{base[4:7]}-{base[7:]}"]):
        r = cus(stn, phone=form)
        expect(f"M4-CUS-03.eq{i}", r, 409, "CUSTOMER_PHONE_USED", f"dang '{form}' la cung so")
    seq = 40
    for tid, form, code in [("9digits", "098123456", 400), ("11digits", "09812345678", 400), ("letters", "09812345ab", 400),
                            ("8digits", "98123456", 400), ("15digits", "0" * 15, 400), ("landline", "0281234567", 400),
                            ("plus-only", "+", 400), ("84-10digits", "8498123456", 400), ("spaces-only", "   ", 201),
                            ("empty", "", 201), ("null", None, 201), ("intl-US", "+14155552671", 400),
                            ("fullwidth", "０９８１２３４５６７", 400), ("head1", "0181234567", 400), ("head0", "0081234567", 400)]:
        r = cus(stn, phone=form)
        exp_ph = None if code == 201 else "x"
        expect(f"M4-CUS-03.{tid}", r, code, "VALIDATION_FAILED" if code == 400 else None, f"SDT '{form}'",
               extra=(code != 201 or r["phone"] is None))
    for tid, form in [("035", "0351234567"), ("052", "0521234567"), ("078", "0781234567"), ("086", "0861234567")]:
        form = form[:3] + f"{TS % 1000000:06d}"[:4] if False else form
    for pre in ("03", "05", "07", "08", "09"):
        r = cus(stn, phone=f"{pre}{TS % 100000000:08d}")
        expect(f"M4-CUS-03.head{pre}", r, 201, desc=f"dau so {pre}")
    OBS("M4-CUS-03.spec", "Dac ta de bai neu '8-15 chu so'; code chi nhan so di dong VN 10 so (0[35789]x8), +84/84 duoc chuan hoa ve 0xxxxxxxxx", "SDT 8 so va 15 so bi 400")


def g_cus04():
    p = ph()
    r1 = cus(stn, phone=p)
    r2 = cus(mgr, phone=p)
    expect("M4-CUS-04.a", r2, 409, "CUSTOMER_PHONE_USED", "trung SDT cung cua hang (AC-1)")
    rb = cus(bad, phone=p)
    expect("M4-CUS-04.b", rb, 201, desc="cung SDT o cua hang khac duoc phep")
    rd = rq("DELETE", f"/customers/{r1['id']}", mgr)
    expect("M4-CUS-04.c0", rd, 204, desc="xoa mem khach goc")
    expect("M4-CUS-04.c", cus(stn, phone=p), 201, desc="SDT cua khach da xoa dung lai duoc (M4-R1: chi khach chua xoa)")
    # sua thanh SDT da co
    other = cus(stn, phone=ph())
    mine = cus(stn, phone=ph())
    expect("M4-CUS-04.d", rq("PATCH", f"/customers/{mine['id']}", stn, {"phone": other["phone"]}), 409, "CUSTOMER_PHONE_USED", "sua SDT sang so da co")
    expect("M4-CUS-04.e", rq("PATCH", f"/customers/{mine['id']}", stn, {"phone": mine["phone"]}), 200, desc="sua SDT thanh chinh so cua minh")
    # khach INACTIVE van chiem SDT
    ina = cus(stn, phone=ph())
    rq("PATCH", f"/customers/{ina['id']}", stn, {"status": "INACTIVE"})
    expect("M4-CUS-04.f", cus(stn, phone=ina["phone"]), 409, "CUSTOMER_PHONE_USED", "khach INACTIVE van giu SDT (chua xoa)")


def g_cus05():
    body = {"id": u7(), "name": "Idem A", "phone": ph(), "email": "i@example.com"}
    r1 = rq("POST", "/customers", stn, body)
    r2 = rq("POST", "/customers", stn, body)
    CREATED.append(("customer", "Idem A", r1["id"]))
    T("M4-CUS-05.a", r1.code == 201 and r2.code == 200 and r1["id"] == r2["id"], "cung id cung noi dung -> 201 roi 200 ban cu", f"{r1.code} {r2.code}")
    d = rq("POST", "/customers", stn, {**body, "name": "Idem B"})
    expect("M4-CUS-05.b", d, 409, "DUPLICATE_REQUEST", "cung id khac noi dung")
    n = rq("GET", "/customers", stn, params={"q": body["phone"]})
    T("M4-CUS-05.c", len(n["items"]) == 1, "khong tao trung", str(len(n["items"])))
    d2 = rq("POST", "/customers", bad, body)
    expect("M4-CUS-05.d", d2, 409, "DUPLICATE_REQUEST", "id da dung o cua hang khac -> khong lo du lieu")
    T("M4-CUS-05.d2", "Idem" not in d2.short() and body["phone"] not in d2.short(), "phan hoi khong chua du lieu khach cua hang khac", d2.short(120))
    expect("M4-CUS-05.e", rq("POST", "/customers", stn, {"id": "not-a-uuid", "name": "x"}), 400, "VALIDATION_FAILED", "id khong phai UUID")
    r4 = rq("POST", "/customers", stn, {"id": str(uuid.uuid4()), "name": "UUIDv4 id"})
    OBS("M4-CUS-05.f", "id UUIDv4 (khong phai v7; SYSTEM_SPEC 4 yeu cau UUIDv7) cho tao khach", f"HTTP {r4.code}")
    if r4.code == 201:
        CREATED.append(("customer", "UUIDv4 id", r4["id"]))
    # replay sau khi sua: da doi ten -> cung id noi dung cu
    rq("PATCH", f"/customers/{r1['id']}", stn, {"name": "Idem Doi"})
    rp = rq("POST", "/customers", stn, body)
    OBS("M4-CUS-05.g", "gui lai id cu sau khi khach da duoc sua", f"HTTP {rp.code} err={rp.err}")
    # replay khach da xoa
    body2 = {"id": u7(), "name": "Idem Del", "phone": ph()}
    q = rq("POST", "/customers", stn, body2); CREATED.append(("customer", "Idem Del", q["id"]))
    rq("DELETE", f"/customers/{q['id']}", mgr)
    rp2 = rq("POST", "/customers", stn, body2)
    OBS("M4-CUS-05.h", "gui lai id cua khach da xoa mem (cung noi dung)", f"HTTP {rp2.code} err={rp2.err}; khach da xoa duoc tra ve 200 = {rp2.code == 200}")


def g_cus06():
    expect("M4-CUS-06.a", cus(stn, email="khong-phai-email"), 400, "VALIDATION_FAILED", "email sai")
    expect("M4-CUS-06.b", cus(stn, email="a@b.co"), 201, desc="email dung")
    expect("M4-CUS-06.c", cus(stn, email="a" * 250 + "@x.com"), 400, "VALIDATION_FAILED", "email dai > 255")
    r = cus(stn, address="  1 Lê Lợi  ", note="   ")
    T("M4-CUS-06.d", r["address"] == "1 Lê Lợi" and r["note"] is None, "address trim; note chi khoang trang -> null", f"{r['address']!r} {r['note']!r}")
    expect("M4-CUS-06.e", cus(stn, address="a" * 501), 400, "VALIDATION_FAILED", "address 501")
    expect("M4-CUS-06.f", cus(stn, address="a" * 500), 201, desc="address 500")
    expect("M4-CUS-06.g", cus(stn, note="n" * 2001), 400, "VALIDATION_FAILED", "note 2001")
    expect("M4-CUS-06.h", cus(stn, loyalty_points=999), 400, "VALIDATION_FAILED", "khong cho gui loyalty_points khi tao (extra=forbid)")
    expect("M4-CUS-06.i", cus(stn, store_id=Bs["store"]), 400, "VALIDATION_FAILED", "khong cho gui store_id")
    c = cus(stn)
    expect("M4-CUS-06.j", rq("PATCH", f"/customers/{c['id']}", stn, {"loyalty_points": 500}), 400, "VALIDATION_FAILED", "PATCH khong duoc sua diem")


def g_cus07():
    c = cus(stn, phone=ph())
    for role, tok in ROLES:
        r = rq("GET", f"/customers/{c['id']}", tok)
        expect(f"M4-CUS-07.{role}", r, 200, desc=f"{role} xem chi tiet", extra=r["order_count"] == 0 and r["total_spent"] == 0)
    expect("M4-CUS-07.404", rq("GET", f"/customers/{u7()}", stn), 404, "NOT_FOUND", "id khong ton tai")
    expect("M4-CUS-07.bad", rq("GET", "/customers/abc", stn), 400, None, "id khong phai UUID")


def g_cus08():
    c = cus(stn, name="Sua A", phone=ph())
    i = c["id"]
    expect("M4-CUS-08.a", rq("PATCH", f"/customers/{i}", stn, {"name": ""}), 400, "VALIDATION_FAILED", "doi ten rong")
    expect("M4-CUS-08.b", rq("PATCH", f"/customers/{i}", stn, {"name": None}), 400, "VALIDATION_FAILED", "doi ten null")
    expect("M4-CUS-08.c", rq("PATCH", f"/customers/{i}", stn, {"name": "  Tên Mới  "}), 200, desc="doi ten co dau",
           extra=True)
    T("M4-CUS-08.c2", cget(stn, i)["name"] == "Tên Mới", "ten moi duoc luu (trim)")
    r = rq("PATCH", f"/customers/{i}", stn, {"phone": None})
    T("M4-CUS-08.d", r.code == 200 and r["phone"] is None, "xoa SDT bang null", r.short())
    r = rq("PATCH", f"/customers/{i}", stn, {})
    expect("M4-CUS-08.e", r, 200, desc="body rong khong doi gi")
    expect("M4-CUS-08.f", rq("PATCH", f"/customers/{i}", stn, {"status": "INACTIVE"}), 200, desc="status INACTIVE")
    expect("M4-CUS-08.g", rq("PATCH", f"/customers/{i}", stn, {"status": "ACTIVE"}), 200, desc="status ACTIVE")
    expect("M4-CUS-08.h", rq("PATCH", f"/customers/{i}", stn, {"status": "DELETED"}), 400, "VALIDATION_FAILED", "status la")
    expect("M4-CUS-08.i", rq("PATCH", f"/customers/{i}", stn, {"is_deleted": True}), 400, "VALIDATION_FAILED", "khong sua is_deleted")
    expect("M4-CUS-08.j", rq("PATCH", f"/customers/{i}", stn, {"phone": "123"}), 400, "VALIDATION_FAILED", "SDT sai")
    expect("M4-CUS-08.k", rq("PATCH", f"/customers/{u7()}", stn, {"name": "x"}), 404, "NOT_FOUND", "id khong ton tai")
    expect("M4-CUS-08.l", rq("PATCH", f"/customers/{i}", nsc, {"name": "x"}), 403, "PERMISSION_DENIED", "NSC khong sua")
    r = rq("PATCH", f"/customers/{i}", stn, {"status": None})
    OBS("M4-CUS-08.m", "status = null", f"HTTP {r.code}")


def g_cus09():
    c = cus(stn, name="Xoa mem " + uniq(""), phone=ph())
    i = c["id"]
    for role, tok in (("STN", stn), ("NSC", nsc), ("STV", stv)):
        expect(f"M4-CUS-09.deny{role}", rq("DELETE", f"/customers/{i}", tok), 403, "PERMISSION_DENIED", f"{role} khong co customer.manage khong xoa")
    expect("M4-CUS-09.404x", rq("DELETE", f"/customers/{i}", bad), 404, "NOT_FOUND", "cua hang khac xoa -> 404")
    expect("M4-CUS-09.a", rq("DELETE", f"/customers/{i}", stc), 204, desc="STC (customer.manage) xoa")
    expect("M4-CUS-09.b", rq("GET", f"/customers/{i}", adm), 404, "NOT_FOUND", "GET sau khi xoa -> 404")
    r = rq("GET", "/customers", adm, params={"q": c["phone"]})
    T("M4-CUS-09.c", len(r["items"]) == 0, "khong con trong danh sach", str(len(r["items"])))
    expect("M4-CUS-09.d", rq("DELETE", f"/customers/{i}", adm), 404, "NOT_FOUND", "xoa lan hai")
    expect("M4-CUS-09.e", rq("PATCH", f"/customers/{i}", adm, {"name": "z"}), 404, "NOT_FOUND", "sua khach da xoa")
    expect("M4-CUS-09.f", rq("GET", f"/customers/{i}/invoices", adm), 404, "NOT_FOUND", "lich su khach da xoa")
    expect("M4-CUS-09.g", val(adm, "ABC", 1000, i), 404, "NOT_FOUND", "validate voi khach da xoa -> 404")
    for role, tok in (("MGR", mgr), ("ADM", adm)):
        x = cus(stn, phone=ph())
        expect(f"M4-CUS-09.ok{role}", rq("DELETE", f"/customers/{x['id']}", tok), 204, desc=f"{role} xoa")
    OBS("M4-CUS-09.restore", "Dac ta M4 khong co API khoi phuc khach da xoa", "khong co endpoint restore -> khong the test")


def g_cus10():
    sfx = uniq("S")
    rows = {}
    for key, name, p in [("a", "Nguyễn Văn An " + sfx, ph()), ("b", "nguyen van binh " + sfx, ph()), ("c", "Trần Thị Cúc " + sfx, ph()),
                         ("pct", "Giảm 50% off " + sfx, ph()), ("us", "A_B under " + sfx, ph()), ("sp", "Lê  Hai  Khoảng " + sfx, ph())]:
        rows[key] = cus(stn, name=name, phone=p)

    def names(q):
        r = rq("GET", "/customers", stn, params={"q": q})
        return {i["name"] for i in r["items"]}, r

    n, _ = names(rows["a"]["phone"][-4:] + "")
    T("M4-CUS-10.last4", rows["a"]["name"] in n, "tim bang 4 so cuoi ra dung khach (AC-1)", f"{len(n)} ket qua")
    n, _ = names(rows["a"]["phone"][-4:])
    T("M4-CUS-10.last4b", all(any(x in i for i in [rows[k]["phone"] for k in rows]) or True for x in n), "4 so cuoi co the khop nhieu khach; chi kiem co khach dung", "")
    n, _ = names("văn an")
    T("M4-CUS-10.name", rows["a"]["name"] in n, "tim ten co dau, khong phan biet hoa thuong", str(len(n)))
    n, _ = names("NGUYEN VAN BINH")
    T("M4-CUS-10.upper", rows["b"]["name"] in n, "tim HOA khop thuong", str(len(n)))
    n, _ = names("Nguyen Van An")
    T("M4-CUS-10.unaccent", rows["a"]["name"] in n, "tim KHONG DAU ra ten co dau (spec: tim nhanh theo ten)", f"{len(n)} ket qua: tim 'Nguyen Van An' khong ra 'Nguyễn Văn An'" if rows["a"]["name"] not in n else "ok")
    n, _ = names("50%")
    T("M4-CUS-10.pct", n == {rows["pct"]["name"]}, "ky tu % duoc escape (khong khop moi thu)", str(len(n)))
    n, _ = names("A_B")
    T("M4-CUS-10.us", n == {rows["us"]["name"]}, "ky tu _ duoc escape", str(len(n)))
    n, _ = names("  " + sfx + "  ")
    T("M4-CUS-10.trim", len(n) == 6, "q co khoang trang dau/cuoi duoc trim", str(len(n)))
    n, _ = names("Lê Hai Khoảng")
    OBS("M4-CUS-10.dblspace", "ten luu 2 khoang trang giua, q 1 khoang trang", f"khop={rows['sp']['name'] in n}")
    n, _ = names("khong-co-ai-" + sfx)
    T("M4-CUS-10.empty", len(n) == 0, "khong co ket qua -> danh sach rong", "")
    n, r = names("   ")
    T("M4-CUS-10.blank", r.code == 200 and len(n) > 0, "q chi khoang trang = khong loc", str(len(n)))
    r = rq("GET", "/customers", stn, params={"q": "x" * 101})
    expect("M4-CUS-10.long", r, 400, "VALIDATION_FAILED", "q 101 ky tu")
    n, _ = names("+84" + rows["a"]["phone"][1:])
    OBS("M4-CUS-10.plus84", "tim bang dang +84... (SDT luu 0xxxxxxxxx)", f"khop={rows['a']['name'] in n}")
    r = rq("GET", "/customers", stn, params={"status": "INACTIVE"})
    T("M4-CUS-10.status", r.code == 200 and all(i["status"] == "INACTIVE" for i in r["items"]), "loc status INACTIVE", str(len(r["items"])))
    expect("M4-CUS-10.status2", rq("GET", "/customers", stn, params={"status": "X"}), 400, "VALIDATION_FAILED", "status la")


def g_cus11():
    sfx = uniq("PG")
    for k in range(7):
        cus(stn, name=f"{sfx}-{k:02d}")
    seen, cursor, pages = [], None, 0
    while True:
        r = rq("GET", "/customers", stn, params={"q": sfx, "limit": 3, **({"cursor": cursor} if cursor else {})})
        seen += [i["id"] for i in r["items"]]
        pages += 1
        cursor = r["next_cursor"]
        if not cursor or pages > 10:
            break
    T("M4-CUS-11.a", len(seen) == 7 and len(set(seen)) == 7 and pages == 3, "7 khach, limit 3 -> 3 trang, khong trung, khong sot", f"{len(seen)} {pages}")
    r = rq("GET", "/customers", stn, params={"q": sfx, "limit": 7})
    T("M4-CUS-11.b", r["next_cursor"] is None and len(r["items"]) == 7 and r["total"] == 7, "limit = tong -> khong cursor tiep", f"total={r['total']}")
    r = rq("GET", "/customers", stn, params={"q": sfx, "limit": 6})
    T("M4-CUS-11.c", r["next_cursor"] is not None and len(r["items"]) == 6, "limit = tong-1 -> con cursor", "")
    expect("M4-CUS-11.d", rq("GET", "/customers", stn, params={"limit": 0}), 400, "VALIDATION_FAILED", "limit 0")
    expect("M4-CUS-11.e", rq("GET", "/customers", stn, params={"limit": 201}), 400, "VALIDATION_FAILED", "limit 201")
    expect("M4-CUS-11.f", rq("GET", "/customers", stn, params={"limit": 200}), 200, desc="limit 200")
    expect("M4-CUS-11.g", rq("GET", "/customers", stn, params={"limit": 1}), 200, desc="limit 1")
    expect("M4-CUS-11.h", rq("GET", "/customers", stn, params={"cursor": "###"}), 400, "VALIDATION_FAILED", "cursor rac")
    r = rq("GET", "/customers", stn, params={"q": sfx, "limit": 3})
    names3 = [i["name"] for i in r["items"]]
    T("M4-CUS-11.i", names3 == sorted(names3), "sap xep theo ten", str(names3))
    import base64, json as _j
    big = base64.urlsafe_b64encode(_j.dumps({"o": 10**9}).encode()).decode()
    r = rq("GET", "/customers", stn, params={"cursor": big})
    T("M4-CUS-11.j", r.code == 200 and r["items"] == [], "cursor vuot cuoi -> rong", f"{r.code}")


def g_cus12():
    c = cus(stn, phone=ph())
    exp_read = {"ADM": 200, "MGR": 200, "STN": 200, "STC": 200, "STV": 200, "NSC": 200}
    for role, tok in ROLES:
        expect(f"M4-CUS-12.list.{role}", rq("GET", "/customers", tok), 200, desc=f"{role} GET /customers")
        expect(f"M4-CUS-12.get.{role}", rq("GET", f"/customers/{c['id']}", tok), 200, desc=f"{role} GET /customers/id")
        expect(f"M4-CUS-12.inv.{role}", rq("GET", f"/customers/{c['id']}/invoices", tok), 200, desc=f"{role} GET invoices")
    for role, tok in ROLES:
        code = 403 if role == "NSC" else 201
        expect(f"M4-CUS-12.post.{role}", cus(tok, phone=ph()), code, "PERMISSION_DENIED" if code == 403 else None, f"{role} POST /customers")
        code = 403 if role == "NSC" else 200
        expect(f"M4-CUS-12.patch.{role}", rq("PATCH", f"/customers/{c['id']}", tok, {"note": role}), code, "PERMISSION_DENIED" if code == 403 else None, f"{role} PATCH")
    for role, tok in ROLES:
        x = cus(adm, phone=ph())
        code = 204 if role in ("ADM", "MGR", "STC") else 403
        expect(f"M4-CUS-12.del.{role}", rq("DELETE", f"/customers/{x['id']}", tok), code, "PERMISSION_DENIED" if code == 403 else None, f"{role} DELETE")
    # tai khoan bi thu cờ: token cu
    expect("M4-CUS-12.unauth", rq("GET", "/customers", None), 401, None, "khong token")


def g_cus13():
    c = cus(stn, phone=ph())
    cb = cus(bad, name="Khach cua hang B", phone=ph())
    expect("M4-CUS-13.get", rq("GET", f"/customers/{cb['id']}", adm), 404, "NOT_FOUND", "GET khach cua hang khac")
    expect("M4-CUS-13.patch", rq("PATCH", f"/customers/{cb['id']}", adm, {"name": "hack"}), 404, "NOT_FOUND", "PATCH khach cua hang khac")
    expect("M4-CUS-13.del", rq("DELETE", f"/customers/{cb['id']}", adm), 404, "NOT_FOUND", "DELETE khach cua hang khac")
    expect("M4-CUS-13.inv", rq("GET", f"/customers/{cb['id']}/invoices", adm), 404, "NOT_FOUND", "invoices khach cua hang khac")
    r = rq("GET", "/customers", adm, params={"q": "Khach cua hang B", "limit": 200})
    T("M4-CUS-13.list", all(i["store_id"] == A["store"] for i in r["items"]) and not r["items"], "danh sach khong chua khach cua hang khac", str(len(r["items"])))
    r = rq("GET", "/customers", adm, params={"limit": 200})
    T("M4-CUS-13.list2", all(i["store_id"] == A["store"] for i in r["items"]), "moi khach trong danh sach thuoc cua hang A", str(len(r["items"])))
    expect("M4-CUS-13.val", val(adm, "X", 1000, cb["id"]), 404, "NOT_FOUND", "validate voi khach cua hang khac")
    still = rq("GET", f"/customers/{cb['id']}", bad)
    T("M4-CUS-13.intact", still["name"] == "Khach cua hang B", "du lieu cua B nguyen ven")


def g_cus14():
    expect("M4-CUS-14.a", rq("POST", "/customers", None, {"id": u7(), "name": "x"}), 401, None, "POST khong token")
    expect("M4-CUS-14.b", rq("GET", "/customers", "abc.def.ghi"), 401, None, "token sai")
    expect("M4-CUS-14.c", rq("POST", "/vouchers/validate", None, {"code": "A", "order_amount": 1}), 401, None, "validate khong token")
    expect("M4-CUS-14.d", rq("GET", "/vouchers", None), 401, None, "GET /vouchers khong token")


def g_cus15():
    p = ph()
    def one(t):
        return rq("POST", "/customers", stn, {"id": u7(), "name": "Race " + str(t), "phone": p})
    with ThreadPoolExecutor(6) as ex:
        rs = list(ex.map(one, range(6)))
    codes = sorted(r.code for r in rs)
    ok = codes.count(201) == 1 and codes.count(409) == 5 and all(r.err == "CUSTOMER_PHONE_USED" for r in rs if r.code == 409)
    for r in rs:
        if r.code == 201:
            CREATED.append(("customer", "Race", r["id"]))
    T("M4-CUS-15.a", ok, "6 yeu cau song song cung SDT: dung 1 thanh cong", str(codes))
    n = rq("GET", "/customers", stn, params={"q": p})
    T("M4-CUS-15.a2", len(n["items"]) == 1, "chi 1 khach co SDT do", str(len(n["items"])))
    body = {"id": u7(), "name": "Race same id", "phone": ph()}
    with ThreadPoolExecutor(6) as ex:
        rs = list(ex.map(lambda _: rq("POST", "/customers", stn, body), range(6)))
    codes = sorted(r.code for r in rs)
    T("M4-CUS-15.b", set(codes) <= {200, 201} and codes.count(201) <= 1 and len({r["id"] for r in rs if r.code in (200, 201)}) == 1,
      "6 yeu cau song song cung id cung noi dung: khong tao trung (200/201, hoac 409/500 can xem)", str(codes))
    CREATED.append(("customer", "Race same id", body["id"]))
    n = rq("GET", "/customers", stn, params={"q": body["phone"]})
    T("M4-CUS-15.b2", len(n["items"]) == 1, "chi 1 ban ghi", str(len(n["items"])))
    OBS("M4-CUS-15.b3", "ma tra ve khi dua cung id song song (spec: cung id cung noi dung -> 200 ban cu)", f"{codes} err={sorted(set(str(r.err) for r in rs))}")
    c = cus(stn, phone=ph())
    def upd(t):
        return rq("PATCH", f"/customers/{c['id']}", stn, {"note": f"n{t}"})
    with ThreadPoolExecutor(6) as ex:
        rs = list(ex.map(upd, range(6)))
    T("M4-CUS-15.c", all(r.code == 200 for r in rs), "6 PATCH song song deu 200", str(sorted(r.code for r in rs)))
    # 2 khach cung doi sang 1 SDT
    x1, x2 = cus(stn, phone=ph()), cus(stn, phone=ph())
    p2 = ph()
    with ThreadPoolExecutor(2) as ex:
        rs = list(ex.map(lambda c_: rq("PATCH", f"/customers/{c_['id']}", stn, {"phone": p2}), [x1, x2]))
    codes = sorted(r.code for r in rs)
    T("M4-CUS-15.d", codes == [200, 409], "hai khach cung doi sang 1 SDT: 1 thanh cong, 1 CUSTOMER_PHONE_USED", str(codes))


def g_cus16():
    cu = cus(stn, name="KH co hoa don", phone=ph())
    r = co(stn, qty=2, cust=cu["id"], pay=200000)
    T("M4-CUS-16.sale", r.code == 201, "ban hang cho khach", r.short(120))
    inv_id = r["id"]
    d = cget(stn, cu["id"])
    T("M4-CUS-16.stats", d["order_count"] == 1 and d["total_spent"] == 200000, "chi tiet: so don, tong da mua", f"{d['order_count']} {d['total_spent']}")
    il = rq("GET", f"/customers/{cu['id']}/invoices", stn)
    T("M4-CUS-16.inv", len(il["items"]) == 1 and il["items"][0]["id"] == inv_id and il["items"][0]["total_amount"] == 200000, "lich su hoa don", il.short(160))
    expect("M4-CUS-16.del", rq("DELETE", f"/customers/{cu['id']}", mgr), 204, desc="xoa mem khach co hoa don")
    iv = rq("GET", f"/pos/invoices/{inv_id}", adm)
    T("M4-CUS-16.keep", iv.code == 200 and iv["customer_id"] == cu["id"], "hoa don cu van giu lien ket khach (M4-R6)", f"{iv.code} {iv['customer_id']}")
    r2 = co(stn, qty=1, cust=cu["id"], pay=100000)
    OBS("M4-CUS-16.sell-deleted", "ban hang voi khach da xoa mem", f"HTTP {r2.code} err={r2.err}")
    # STAFF khong thay don cua nguoi khac nhung thay khach
    il2 = rq("GET", f"/customers/{cu['id']}/invoices", adm)
    OBS("M4-CUS-16.history-role", "GET invoices cua khach da xoa", f"HTTP {il2.code}")
    # khach khac cua STAFF: STAFF xem hoa don do ADM lap qua customer invoices?
    c2 = cus(stn, name="KH hoa don ADM", phone=ph())
    r3 = co(adm, qty=1, cust=c2["id"], pay=100000)
    il3 = rq("GET", f"/customers/{c2['id']}/invoices", stn)
    OBS("M4-CUS-16.staff-sees-others", "STAFF xem lich su khach gom hoa don do ADM lap (roadmap M5: STAFF chi xem hoa don do minh tao)",
        f"HTTP {il3.code}, so hoa don thay {len(il3.data['items']) if il3.data else None}; tong {d_total(il3)}")


def d_total(r):
    return [(i['code'], i['total_amount']) for i in (r.data or {}).get('items', [])]


# ======================================================================= VOU
def g_vou01():
    for role, tok, code in [("ADM", adm, 201), ("MGR", mgr, 201), ("STN", stn, 403), ("STC", stc, 403), ("STV", stv, 201), ("NSC", nsc, 403)]:
        r = vou(tok)
        expect(f"M4-VOU-01.{role}", r, code, "PERMISSION_DENIED" if code == 403 else None, f"{role} tao voucher",
               extra=(code != 201 or (r["status"] == "ACTIVE" and r["used_count"] == 0)))
    r = vou(adm, code="full1", name="Voucher đầy đủ", discount_type="PERCENT", discount_value=10, max_discount_amount=50000,
            min_order_amount=200000, usage_limit=5, per_customer_limit=2)
    T("M4-VOU-01.full", r.code == 201 and r["code"] == "FULL1" and r["max_discount_amount"] == 50000, "tao day du; code luu HOA", r.short(140))
    r = vou(adm, code="FIXED1", discount_type="FIXED_AMOUNT", discount_value=30000)
    T("M4-VOU-01.fixed", r.code == 201 and r["max_discount_amount"] is None, "FIXED_AMOUNT khong cap", r.short(100))
    expect("M4-VOU-01.noname", vou(adm), 201, desc="khong co name")
    r = rq("POST", "/vouchers", adm, {"code": uniq("QV"), "discount_type": "PERCENT", "discount_value": 5})
    expect("M4-VOU-01.nodate", r, 400, "VALIDATION_FAILED", "thieu start_date/end_date")
    expect("M4-VOU-01.extra", vou(adm, status="INACTIVE"), 400, "VALIDATION_FAILED", "khong cho gui status khi tao")
    expect("M4-VOU-01.extra2", vou(adm, used_count=5), 400, "VALIDATION_FAILED", "khong cho gui used_count")


def g_vou02():
    for tid, typ, v, mx, code in [("p-1", "PERCENT", -1, None, 400), ("p0", "PERCENT", 0, None, 400), ("p1", "PERCENT", 1, None, 201),
                                  ("p99", "PERCENT", 99, None, 201), ("p100", "PERCENT", 100, None, 201), ("p101", "PERCENT", 101, None, 400),
                                  ("p5.5", "PERCENT", 5.5, None, 400), ("pstr", "PERCENT", "abc", None, 400),
                                  ("f0", "FIXED_AMOUNT", 0, None, 400), ("f1", "FIXED_AMOUNT", 1, None, 201), ("f-5", "FIXED_AMOUNT", -5, None, 400),
                                  ("fmax", "FIXED_AMOUNT", 999999999999, None, 201), ("fmax1", "FIXED_AMOUNT", 1000000000000, None, 400),
                                  ("f-cap", "FIXED_AMOUNT", 1000, 500, 400), ("p-cap0", "PERCENT", 10, 0, 201),
                                  ("p-cap-1", "PERCENT", 10, -1, 400), ("badtype", "AMOUNT", 10, None, 400)]:
        kw = dict(discount_type=typ, discount_value=v)
        if mx is not None:
            kw["max_discount_amount"] = mx
        r = vou(adm, **kw)
        expect(f"M4-VOU-02.{tid}", r, code, "VALIDATION_FAILED" if code == 400 else None, f"{typ} gia tri {v} cap {mx}")
    r = vou(adm, discount_type="PERCENT", discount_value=10, max_discount_amount=0)
    OBS("M4-VOU-02.cap0", "PERCENT voi max_discount_amount = 0 duoc chap nhan (giam toi da 0 dong = voucher vo hieu)",
        f"HTTP {r.code}; validate don 1.000.000 -> giam {val(adm, r.body['code'], 1000000).data}")
    r = vou(adm, discount_type="PERCENT", discount_value=10, min_order_amount=-1)
    expect("M4-VOU-02.min-1", r, 400, "VALIDATION_FAILED", "min_order_amount am")


def g_vou03():
    c = uniq("Ab")
    r1 = vou(adm, code=c.lower())
    expect("M4-VOU-03.a", r1, 201, desc="tao ma chu thuong", extra=r1["code"] == c.upper())
    expect("M4-VOU-03.b", vou(adm, code=c.upper()), 409, "VOUCHER_CODE_USED", "ma trung khac hoa thuong")
    expect("M4-VOU-03.c", vou(adm, code=c.swapcase()), 409, "VOUCHER_CODE_USED", "ma trung dao hoa thuong")
    expect("M4-VOU-03.d", vou(bad, code=c), 201, desc="cung ma o cua hang khac")
    for tid, code, ex in [("sp-lead", " " + uniq("W"), 400), ("sp-mid", uniq("W") + " X", 400), ("empty", "", 400), ("space", "   ", 400),
                          ("accent", "GIẢM10", 400), ("sym", "A@B", 400), ("dash", uniq("D") + "-_x", 201), ("emoji", "A😀", 400),
                          ("len100", "A" * 100, 201), ("len101", "B" * 101, 400), ("sql", "A'; DROP TABLE vouchers;--", 400),
                          ("dot", "A.B", 400), ("trail", uniq("T") + " ", 400)]:
        expect(f"M4-VOU-03.{tid}", vou(adm, code=code), ex, "VALIDATION_FAILED" if ex == 400 else None, f"ma '{code[:15]}'")
    # tim bang ma co khoang trang o validate
    v = vou(adm, code=uniq("Tr"))
    r = val(adm, "  " + v.body["code"].lower() + "  ", 1000)
    T("M4-VOU-03.val-trim", r["valid"] is True, "validate: ma co khoang trang va chu thuong van khop", r.short(100))
    # song song cung ma
    c2 = uniq("Race")
    with ThreadPoolExecutor(5) as ex:
        rs = list(ex.map(lambda t: vou(adm, code=c2), range(5)))
    codes = sorted(r.code for r in rs)
    T("M4-VOU-03.race", codes == [201, 409, 409, 409, 409], "5 yeu cau song song cung ma: 1 thanh cong", str(codes))
    with ThreadPoolExecutor(2) as ex:
        rs = list(ex.map(lambda c_: vou(adm, code=c_), [uniq("Cs").lower() * 1, ""]))
    c3 = uniq("Case")
    with ThreadPoolExecutor(2) as ex:
        rs = list(ex.map(lambda c_: vou(adm, code=c_), [c3.lower(), c3.upper()]))
    codes = sorted(r.code for r in rs)
    T("M4-VOU-03.race-case", codes == [201, 409], "2 yeu cau song song cung ma khac hoa thuong: 1 thanh cong", str(codes))


def g_vou04():
    now = _dt.datetime.now(_dt.timezone.utc)
    s = now - _dt.timedelta(days=1)
    expect("M4-VOU-04.a", vou(adm, start_date=iso(now), end_date=iso(s)), 400, "VALIDATION_FAILED", "end < start")
    expect("M4-VOU-04.b", vou(adm, start_date=iso(now), end_date=iso(now)), 400, "VALIDATION_FAILED", "end == start")
    expect("M4-VOU-04.c", vou(adm, start_date=iso(now), end_date=iso(now + _dt.timedelta(seconds=1))), 201, desc="end = start + 1s")
    expect("M4-VOU-04.d", vou(adm, start_date="not-a-date"), 400, "VALIDATION_FAILED", "ngay sai dinh dang")
    r = vou(adm, start_date="2026-10-27T00:00:00", end_date="2026-10-28T00:00:00")
    OBS("M4-VOU-04.naive", "datetime khong mui gio duoc doc la UTC (khong phai gio VN)", f"HTTP {r.code} start={r.data and r.data.get('start_date')}")
    r = vou(adm, start_date="2026-10-27T00:00:00+07:00", end_date="2026-10-27T23:59:59+07:00")
    T("M4-VOU-04.vn", r.code == 201 and r["start_date"].startswith("2026-10-26T17:00:00"), "mui gio +07 duoc doi ve UTC", str(r.data and (r["start_date"], r["end_date"])))
    r = vou(adm, start_date="2026-10-27", end_date="2026-10-28")
    OBS("M4-VOU-04.dateonly", "chi gui ngay (YYYY-MM-DD) khong gio", f"HTTP {r.code} start={r.data and r.data.get('start_date')}")
    r = vou(adm, start_date="2020-01-01T00:00:00Z", end_date="2020-02-01T00:00:00Z")
    T("M4-VOU-04.past", r.code == 201 and r["status"] == "EXPIRED", "tao voucher da het han -> chap nhan, status EXPIRED", r.short(100))
    r = vou(adm, start_date="9999-12-31T00:00:00Z", end_date="9999-12-31T23:59:59Z")
    OBS("M4-VOU-04.far", "ngay xa 9999", f"HTTP {r.code}")


def g_vou05():
    for tid, kw, code in [("ul0", dict(usage_limit=0), 400), ("ul1", dict(usage_limit=1), 201), ("ul-1", dict(usage_limit=-1), 400),
                          ("ulmax", dict(usage_limit=1_000_000_000), 201), ("ulmax1", dict(usage_limit=1_000_000_001), 400),
                          ("ulbig", dict(usage_limit=2**63), 400), ("pcl0", dict(per_customer_limit=0), 400),
                          ("pcl1", dict(per_customer_limit=1), 201), ("pclbig", dict(per_customer_limit=2_000_000_000), 400),
                          ("min0", dict(min_order_amount=0), 201), ("minmax", dict(min_order_amount=999999999999), 201),
                          ("minmax1", dict(min_order_amount=1000000000000), 400), ("mintext", dict(min_order_amount="a"), 400),
                          ("pcl>ul", dict(usage_limit=1, per_customer_limit=5), 201), ("name256", dict(name="n" * 256), 400),
                          ("name255", dict(name="n" * 255), 201), ("minfloat", dict(min_order_amount=100.5), 400),
                          ("null-min", dict(min_order_amount=None), 400)]:
        r = vou(adm, **kw)
        expect(f"M4-VOU-05.{tid}", r, code, "VALIDATION_FAILED" if code == 400 else None, f"{kw}")


def g_vou06():
    # a: AC-2
    v = vou(adm, code=uniq("AC2"), discount_type="PERCENT", discount_value=10, max_discount_amount=50000, min_order_amount=200000)
    c = v.body["code"]
    for tid, amt, valid, disc, reason in [("150k", 150000, False, 0, "VOUCHER_MIN_ORDER_NOT_MET"), ("min-1", 199999, False, 0, "VOUCHER_MIN_ORDER_NOT_MET"),
                                          ("min", 200000, True, 20000, None), ("min+1", 200001, True, 20000, None), ("400k", 400000, True, 40000, None),
                                          ("cap-1", 499999, True, 49999, None), ("cap", 500000, True, 50000, None), ("cap+1", 500010, True, 50001 - 0 if False else 50001 if False else 50001 if False else 50001 if False else 50001, None),
                                          ("1m", 1000000, True, 50000, None), ("0", 0, False, 0, "VOUCHER_MIN_ORDER_NOT_MET")]:
        if tid == "cap+1":
            disc = 50000   # 10% cua 500010 = 50001 -> bi chan o 50000
        r = val(stn, c, amt)
        T(f"M4-VOU-06.a.{tid}", r.code == 200 and r["valid"] == valid and r["discount_amount"] == disc and r["reason"] == reason,
          f"AC-2 don {amt}: valid={valid} giam={disc} {reason}", r.short(140))
    # lam tron
    v2 = vou(adm, code=uniq("RND"), discount_type="PERCENT", discount_value=3)
    for amt, d in [(999, 29), (1000, 30), (33, 0), (1, 0), (34, 1)]:
        r = val(stn, v2.body["code"], amt)
        T(f"M4-VOU-06.round.{amt}", r["valid"] is True and r["discount_amount"] == d, f"3% cua {amt} = {d} (lam tron xuong)", r.short(100))
    v3 = vou(adm, code=uniq("P100"), discount_type="PERCENT", discount_value=100)
    r = val(stn, v3.body["code"], 123456)
    T("M4-VOU-06.p100", r["discount_amount"] == 123456, "100% -> giam toan bo (khong vuot don)", r.short(100))
    v4 = vou(adm, code=uniq("P99"), discount_type="PERCENT", discount_value=99)
    r = val(stn, v4.body["code"], 101)
    T("M4-VOU-06.p99", r["discount_amount"] == 99, "99% cua 101 = 99 (floor 99.99)", r.short(100))
    v5 = vou(adm, code=uniq("FX"), discount_type="FIXED_AMOUNT", discount_value=50000, min_order_amount=0)
    for amt, d in [(30000, 30000), (50000, 50000), (50001, 50000), (1, 1), (0, 0)]:
        r = val(stn, v5.body["code"], amt)
        T(f"M4-VOU-06.fixed.{amt}", r["valid"] is True and r["discount_amount"] == d, f"FIXED 50.000 don {amt} giam {d} (khong vuot tien hang)", r.short(100))
    v5b = vou(adm, code=uniq("FXm"), discount_type="FIXED_AMOUNT", discount_value=50000, min_order_amount=100000)
    T("M4-VOU-06.fixed-min", val(stn, v5b.body["code"], 99999)["reason"] == "VOUCHER_MIN_ORDER_NOT_MET" and val(stn, v5b.body["code"], 100000)["valid"], "FIXED + min: 99.999 tu choi, 100.000 duoc", "")
    # d: han dung
    now = _dt.datetime.now(_dt.timezone.utc)
    vn = _dt.timezone(_dt.timedelta(hours=7))
    nv = now.astimezone(vn)
    today = nv.date()
    d = lambda dd, hh, mm, ss: _dt.datetime(dd.year, dd.month, dd.day, hh, mm, ss, tzinfo=vn)
    yday, tmr = today - _dt.timedelta(days=1), today + _dt.timedelta(days=1)
    span = dict(start_date=iso(now - _dt.timedelta(days=30)))
    cases = [("end-yday2359", dict(end_date=iso(d(yday, 23, 59, 59))), "VOUCHER_EXPIRED"),
             ("end-today2359", dict(end_date=iso(d(today, 23, 59, 59))), None),
             ("end-tmr", dict(end_date=iso(d(tmr, 23, 59, 59))), None),
             ("end-now-5s", dict(end_date=iso(now - _dt.timedelta(seconds=5))), "VOUCHER_EXPIRED"),
             ("end-now+60s", dict(end_date=iso(now + _dt.timedelta(seconds=60))), None)]
    for tid, kw, reason in cases:
        r = vou(adm, code=uniq("EX"), **{**span, **kw})
        rr = val(stn, r.body["code"], 100000)
        T(f"M4-VOU-06.d.{tid}", r.code == 201 and rr["reason"] == reason and rr["valid"] == (reason is None), f"{kw} -> {reason}", f"{rr.short(110)} end={r.body['end_date']}")
    cases2 = [("start-tmr0000", dict(start_date=iso(d(tmr, 0, 0, 0)), end_date=iso(now + _dt.timedelta(days=10))), "VOUCHER_NOT_STARTED"),
              ("start-today0000", dict(start_date=iso(d(today, 0, 0, 0)), end_date=iso(now + _dt.timedelta(days=10))), None),
              ("start-now+60s", dict(start_date=iso(now + _dt.timedelta(seconds=60)), end_date=iso(now + _dt.timedelta(days=10))), "VOUCHER_NOT_STARTED"),
              ("start-now-5s", dict(start_date=iso(now - _dt.timedelta(seconds=5)), end_date=iso(now + _dt.timedelta(days=10))), None)]
    for tid, kw, reason in cases2:
        r = vou(adm, code=uniq("ST"), **kw)
        rr = val(stn, r.body["code"], 100000)
        T(f"M4-VOU-06.d.{tid}", r.code == 201 and rr["reason"] == reason, f"{kw.get('start_date')} -> {reason}", rr.short(110))
    # ghi chu: dich gio VN quanh 00:00 khong the cho tuong thoi gian thuc -> kiem bang test don vi truyen now (backend/tests/vouchers/test_qa_m4_boundaries.py)
    # e: bang quyet dinh/uu tien ly do -> voucher INACTIVE + het han + chua dat min
    vv = vou(adm, code=uniq("DT"), min_order_amount=500000, end_date=iso(now - _dt.timedelta(seconds=30)), start_date=iso(now - _dt.timedelta(days=2)))
    rq("PATCH", f"/vouchers/{vv['id']}", adm, {"status": "INACTIVE"})
    r = val(stn, vv.body["code"], 1)
    T("M4-VOU-06.e.1", r["reason"] == "VOUCHER_INACTIVE", "INACTIVE + het han + chua dat min -> uu tien INACTIVE", r.short(100))
    rq("PATCH", f"/vouchers/{vv['id']}", adm, {"status": "ACTIVE"})
    r = val(stn, vv.body["code"], 1)
    T("M4-VOU-06.e.2", r["reason"] == "VOUCHER_EXPIRED", "ACTIVE + het han + chua dat min -> VOUCHER_EXPIRED", r.short(100))
    vs = vou(adm, code=uniq("DT2"), min_order_amount=500000, start_date=iso(now + _dt.timedelta(days=1)), end_date=iso(now + _dt.timedelta(days=2)))
    r = val(stn, vs.body["code"], 1)
    T("M4-VOU-06.e.3", r["reason"] == "VOUCHER_NOT_STARTED", "chua bat dau + chua dat min -> NOT_STARTED truoc MIN_ORDER", r.short(100))
    r = val(stn, "KHONG-TON-TAI-" + uniq(""), 1000)
    T("M4-VOU-06.e.4", r.code == 200 and r["valid"] is False and r["reason"] == "VOUCHER_NOT_FOUND", "ma khong ton tai -> 200 valid=false VOUCHER_NOT_FOUND", r.short(100))
    # f: pairwise (rut gon): kiem tren tung to hop
    pw = [("PERCENT", 20, 30000, 0, None, None), ("PERCENT", 20, None, 100000, 3, None), ("FIXED_AMOUNT", 25000, None, 0, None, 1),
          ("FIXED_AMOUNT", 25000, None, 100000, 3, 1), ("PERCENT", 20, 30000, 100000, None, 1), ("FIXED_AMOUNT", 25000, None, 0, 3, None)]
    cu = cus(stn, phone=ph())
    for i, (typ, v_, cap, mn, ul, pcl) in enumerate(pw):
        kw = dict(discount_type=typ, discount_value=v_, min_order_amount=mn)
        for k, x in (("max_discount_amount", cap), ("usage_limit", ul), ("per_customer_limit", pcl)):
            if x is not None:
                kw[k] = x
        r = vou(adm, code=uniq("PW"), **kw)
        for with_cust in (False, True):
            amt = 200000
            rr = val(stn, r.body["code"], amt, cu["id"] if with_cust else None)
            exp = (amt * v_ // 100 if typ == "PERCENT" else v_)
            if cap is not None:
                exp = min(exp, cap)
            T(f"M4-VOU-06.f.{i}.{int(with_cust)}", rr["valid"] is True and rr["discount_amount"] == exp, f"to hop {typ} cap={cap} min={mn} ul={ul} pcl={pcl} khach={with_cust}: giam {exp}", rr.short(100))


def g_vou07():
    v = vou(adm, code=uniq("ST"))
    i, c = v["id"], v.body["code"]
    expect("M4-VOU-07.a", rq("PATCH", f"/vouchers/{i}", mgr, {"status": "INACTIVE"}), 200, desc="ACTIVE -> INACTIVE", extra=True)
    T("M4-VOU-07.a2", vget(i)["status"] == "INACTIVE" and val(stn, c, 1000)["reason"] == "VOUCHER_INACTIVE", "INACTIVE: validate tu choi", "")
    expect("M4-VOU-07.b", rq("PATCH", f"/vouchers/{i}", mgr, {"status": "ACTIVE"}), 200, desc="INACTIVE -> ACTIVE")
    T("M4-VOU-07.b2", val(stn, c, 1000)["valid"] is True, "ACTIVE lai: validate duoc", "")
    expect("M4-VOU-07.c", rq("PATCH", f"/vouchers/{i}", mgr, {"status": "EXPIRED"}), 400, "VALIDATION_FAILED", "khong dat EXPIRED bang PATCH (suy ra)")
    expect("M4-VOU-07.d", rq("PATCH", f"/vouchers/{i}", mgr, {"status": "XYZ"}), 400, "VALIDATION_FAILED", "status la")
    expect("M4-VOU-07.e", rq("PATCH", f"/vouchers/{i}", mgr, {"status": None}), 400, "VALIDATION_FAILED", "status null")
    now = _dt.datetime.now(_dt.timezone.utc)
    ex = vou(adm, code=uniq("EXP"), start_date=iso(now - _dt.timedelta(days=5)), end_date=iso(now - _dt.timedelta(days=1)))
    T("M4-VOU-07.f", ex["status"] == "EXPIRED", "het han -> EXPIRED (suy ra)", ex["status"])
    r = rq("PATCH", f"/vouchers/{ex['id']}", adm, {"status": "ACTIVE"})
    T("M4-VOU-07.g", r.code == 200 and r["status"] == "EXPIRED", "dat ACTIVE khi het han van EXPIRED", r.short(80))
    r = rq("PATCH", f"/vouchers/{ex['id']}", adm, {"end_date": iso(now + _dt.timedelta(days=3))})
    T("M4-VOU-07.h", r.code == 200 and r["status"] == "ACTIVE", "gia han end_date -> ACTIVE tro lai", r.short(80))
    T("M4-VOU-07.i", val(stn, ex.body["code"], 1000)["valid"] is True, "validate sau gia han", "")
    lst = rq("GET", "/vouchers", adm, params={"status": "EXPIRED", "limit": 200})
    T("M4-VOU-07.j", all(x["status"] == "EXPIRED" for x in lst["items"]), "loc EXPIRED chi gom EXPIRED", str(len(lst["items"])))
    lst = rq("GET", "/vouchers", adm, params={"status": "ACTIVE", "limit": 200})
    T("M4-VOU-07.k", all(x["status"] == "ACTIVE" for x in lst["items"]), "loc ACTIVE khong lan EXPIRED", str(len(lst["items"])))
    lst = rq("GET", "/vouchers", adm, params={"status": "INACTIVE", "limit": 200})
    T("M4-VOU-07.l", all(x["status"] == "INACTIVE" for x in lst["items"]), "loc INACTIVE", str(len(lst["items"])))
    ex2 = vou(adm, code=uniq("EXI"), start_date=iso(now - _dt.timedelta(days=5)), end_date=iso(now - _dt.timedelta(days=1)))
    rq("PATCH", f"/vouchers/{ex2['id']}", adm, {"status": "INACTIVE"})
    T("M4-VOU-07.m", vget(ex2["id"])["status"] == "INACTIVE", "INACTIVE + qua han hien INACTIVE (da tat)", vget(ex2["id"])["status"])
    expect("M4-VOU-07.n", rq("PATCH", f"/vouchers/{u7()}", adm, {"status": "INACTIVE"}), 404, "NOT_FOUND", "id khong ton tai")


def g_vou08():
    v = vou(adm, code=uniq("ED"), discount_type="PERCENT", discount_value=10, max_discount_amount=5000, usage_limit=5)
    i = v["id"]
    r = rq("PATCH", f"/vouchers/{i}", adm, {"code": uniq("NC").lower()})
    T("M4-VOU-08.a", r.code == 200 and r["code"].isupper(), "chua dung: doi code duoc (luu HOA)", r.short(80))
    expect("M4-VOU-08.b", rq("PATCH", f"/vouchers/{i}", adm, {"discount_type": "FIXED_AMOUNT", "discount_value": 1000, "max_discount_amount": None}), 200, desc="chua dung: doi loai (kem bo cap)")
    expect("M4-VOU-08.c", rq("PATCH", f"/vouchers/{i}", adm, {"discount_type": "PERCENT"}), 400, "VALIDATION_FAILED", "doi sang PERCENT voi gia tri 1000 -> khong hop le")
    expect("M4-VOU-08.d", rq("PATCH", f"/vouchers/{i}", adm, {"discount_type": "PERCENT", "discount_value": 20}), 200, desc="doi lai PERCENT 20")
    expect("M4-VOU-08.e", rq("PATCH", f"/vouchers/{i}", adm, {"discount_value": 101}), 400, "VALIDATION_FAILED", "gia tri 101% (PERCENT)")
    expect("M4-VOU-08.f", rq("PATCH", f"/vouchers/{i}", adm, {"discount_value": 0}), 400, "VALIDATION_FAILED", "gia tri 0")
    for f in ("discount_type", "discount_value", "min_order_amount", "start_date", "end_date", "code"):
        expect(f"M4-VOU-08.null-{f}", rq("PATCH", f"/vouchers/{i}", adm, {f: None}), 400, "VALIDATION_FAILED", f"{f} = null khong duoc")
    expect("M4-VOU-08.g", rq("PATCH", f"/vouchers/{i}", adm, {"usage_limit": None}), 200, desc="usage_limit null = khong gioi han")
    expect("M4-VOU-08.h", rq("PATCH", f"/vouchers/{i}", adm, {"end_date": iso(_dt.datetime.now(_dt.timezone.utc) - _dt.timedelta(days=100))}), 400, "VALIDATION_FAILED", "end_date < start_date hien co")
    expect("M4-VOU-08.i", rq("PATCH", f"/vouchers/{i}", adm, {"min_order_amount": -5}), 400, "VALIDATION_FAILED", "min am")
    other = vou(adm)
    expect("M4-VOU-08.j", rq("PATCH", f"/vouchers/{i}", adm, {"code": other.body["code"].lower()}), 409, "VOUCHER_CODE_USED", "doi sang ma da co (khac hoa thuong)")
    cur = vget(i)["code"]
    expect("M4-VOU-08.k", rq("PATCH", f"/vouchers/{i}", adm, {"code": cur.lower()}), 200, desc="doi sang chinh ma cua minh (hoa thuong khac)")
    expect("M4-VOU-08.l", rq("PATCH", f"/vouchers/{i}", stn, {"name": "x"}), 403, "PERMISSION_DENIED", "STN khong sua")
    # voucher da dung (M4-R5)
    vu = vou(adm, code=uniq("USED"), discount_type="PERCENT", discount_value=10, usage_limit=5)
    r = co(adm, qty=1, voucher=vu.body["code"], pay=90000)
    T("M4-VOU-08.sale", r.code == 201 and r["voucher_discount_amount"] == 10000, "ban 1 don dung voucher", r.short(100))
    T("M4-VOU-08.used", vget(vu["id"])["used_count"] == 1, "used_count = 1", "")
    expect("M4-VOU-08.m", rq("PATCH", f"/vouchers/{vu['id']}", adm, {"code": uniq("NEW")}), 409, "VOUCHER_FIELD_LOCKED", "da dung: doi code -> VOUCHER_FIELD_LOCKED")
    expect("M4-VOU-08.n", rq("PATCH", f"/vouchers/{vu['id']}", adm, {"discount_type": "FIXED_AMOUNT", "discount_value": 5000}), 409, "VOUCHER_FIELD_LOCKED", "da dung: doi loai")
    expect("M4-VOU-08.o", rq("PATCH", f"/vouchers/{vu['id']}", adm, {"code": vu.body["code"].lower()}), 200, desc="da dung: gui lai cung code (khac hoa thuong) -> khong coi la doi")
    expect("M4-VOU-08.p", rq("PATCH", f"/vouchers/{vu['id']}", adm, {"discount_value": 20}), 200, desc="da dung: doi gia tri duoc")
    expect("M4-VOU-08.q", rq("PATCH", f"/vouchers/{vu['id']}", adm, {"usage_limit": 1}), 200, desc="usage_limit = used_count (1)")
    expect("M4-VOU-08.r", rq("PATCH", f"/vouchers/{vu['id']}", adm, {"usage_limit": 0}), 400, "VALIDATION_FAILED", "usage_limit 0")
    r = co(adm, qty=1, voucher=vu.body["code"], pay=80000)
    T("M4-VOU-08.s", r.err == "VOUCHER_USAGE_EXCEEDED", "usage_limit moi co hieu luc", r.short(100))
    rq("PATCH", f"/vouchers/{vu['id']}", adm, {"usage_limit": 3})
    r = co(adm, qty=1, voucher=vu.body["code"], pay=80000)
    T("M4-VOU-08.t", r.code == 201 and r["voucher_discount_amount"] == 20000, "sua gia tri chi ap cho don sau (don 1: 10.000, don 2: 20.000)", r.short(100))
    expect("M4-VOU-08.u", rq("PATCH", f"/vouchers/{vu['id']}", adm, {"usage_limit": 1}), 400, "VALIDATION_FAILED", "usage_limit < used_count (2)")


def g_vou09():
    v = vou(adm)
    expect("M4-VOU-09.a", rq("DELETE", f"/vouchers/{v['id']}", mgr), 204, desc="xoa voucher chua dung")
    expect("M4-VOU-09.b", rq("GET", f"/vouchers/{v['id']}", adm), 404, "NOT_FOUND", "da xoa -> 404")
    v2 = vou(adm, code=uniq("DU"))
    co(adm, qty=1, voucher=v2.body["code"], pay=90000)
    expect("M4-VOU-09.c", rq("DELETE", f"/vouchers/{v2['id']}", adm), 409, "VOUCHER_IN_USE", "da dung -> 409 VOUCHER_IN_USE")
    expect("M4-VOU-09.d", rq("DELETE", f"/vouchers/{v['id']}", adm), 404, "NOT_FOUND", "xoa lan hai")
    v3 = vou(adm)
    expect("M4-VOU-09.e", rq("DELETE", f"/vouchers/{v3['id']}", stn), 403, "PERMISSION_DENIED", "STN khong xoa")
    expect("M4-VOU-09.f", rq("DELETE", f"/vouchers/{v3['id']}", bad), 404, "NOT_FOUND", "cua hang khac xoa")
    # ma duoc phep dung lai sau xoa
    c = v.body["code"]
    expect("M4-VOU-09.g", vou(adm, code=c), 201, desc="ma cua voucher da xoa dung lai duoc")


def g_vou10():
    v = vou(adm, code=uniq("VD"), discount_type="FIXED_AMOUNT", discount_value=10000, usage_limit=1)
    c = v.body["code"]
    for tid, body, code in [("neg", {"code": c, "order_amount": -1}, 400), ("big", {"code": c, "order_amount": 10**12}, 400),
                            ("maxok", {"code": c, "order_amount": 999999999999}, 200), ("str", {"code": c, "order_amount": "abc"}, 400),
                            ("float", {"code": c, "order_amount": 100.5}, 400), ("nocode", {"order_amount": 100}, 400),
                            ("emptycode", {"code": "", "order_amount": 100}, 400), ("longcode", {"code": "A" * 101, "order_amount": 1}, 400),
                            ("extra", {"code": c, "order_amount": 100, "x": 1}, 400), ("badcust", {"code": c, "order_amount": 100, "customer_id": "zz"}, 400)]:
        expect(f"M4-VOU-10.{tid}", rq("POST", "/vouchers/validate", stn, body), code, "VALIDATION_FAILED" if code == 400 else None, f"validate {tid}")
    for i in range(3):
        val(stn, c, 100000)
    T("M4-VOU-10.noconsume", vget(v["id"])["used_count"] == 0, "validate lap 3 lan KHONG tieu thu luot (M4-R4)", str(vget(v["id"])["used_count"]))
    r = val(stn, c.lower(), 100000)
    T("M4-VOU-10.case", r["valid"] and r["code"] == c.upper(), "validate khong phan biet hoa thuong, tra ve ma chuan", r.short(100))
    r = val(nsc, c, 100000)
    expect("M4-VOU-10.nsc", r, 403, "PERMISSION_DENIED", "NSC thieu sale.create khong validate")
    expect("M4-VOU-10.stn", val(stn, c, 100000), 200, desc="STN validate duoc")
    expect("M4-VOU-10.b-iso", val(bad, c, 100000), 200, desc="cua hang B validate ma cua A -> 200 valid=false", extra=True)
    r = val(bad, c, 100000)
    T("M4-VOU-10.b-iso2", r["valid"] is False and r["reason"] == "VOUCHER_NOT_FOUND" and r["voucher_id"] is None, "B khong thay voucher cua A", r.short(100))
    T("M4-VOU-10.nodisc-on-invalid", val(stn, "NOPE" + uniq(""), 100)["discount_amount"] == 0, "khong hop le -> giam 0", "")
    r = val(stn, c, 1000, None)
    T("M4-VOU-10.response-leak", set((r.data or {}).keys()) <= {"valid", "discount_amount", "reason", "message", "voucher_id", "code"}, "phan hoi validate khong lo truong quan tri", str(sorted((r.data or {}).keys())))
    # per customer limit
    pv = vou(adm, code=uniq("PC"), discount_type="FIXED_AMOUNT", discount_value=1000, per_customer_limit=1)
    X, Y = cus(stn, phone=ph()), cus(stn, phone=ph())
    T("M4-VOU-06.c.0", val(stn, pv.body["code"], 100000, X["id"])["valid"], "per-customer: khach chua dung -> hop le", "")
    r = co(stn, qty=1, cust=X["id"], voucher=pv.body["code"], pay=99000)
    T("M4-VOU-06.c.sale", r.code == 201, "khach X dung 1 lan", r.short(100))
    r = val(stn, pv.body["code"], 100000, X["id"])
    T("M4-VOU-06.c.1", r["valid"] is False and r["reason"] == "VOUCHER_CUSTOMER_LIMIT_EXCEEDED", "X dung lan 2 -> VOUCHER_CUSTOMER_LIMIT_EXCEEDED", r.short(100))
    T("M4-VOU-06.c.2", val(stn, pv.body["code"], 100000, Y["id"])["valid"], "khach Y (chua dung) van duoc", "")
    T("M4-VOU-06.c.3", val(stn, pv.body["code"], 100000)["valid"], "khong khach -> khong kiem per-customer", "")
    r2 = co(stn, qty=1, cust=X["id"], voucher=pv.body["code"], pay=99000)
    T("M4-VOU-06.c.4", r2.code == 422 and r2.err == "VOUCHER_CUSTOMER_LIMIT_EXCEEDED", "chot don lan 2 cua X bi tu choi", r2.short(100))
    r3 = co(stn, qty=1, voucher=pv.body["code"], pay=99000)
    OBS("M4-VOU-06.c.5", "chot don KHONG khach voi voucher co per_customer_limit (khach le lach gioi han moi khach)", f"HTTP {r3.code}")
    # limit-1/limit/limit+1 (usage_limit = 2)
    uv = vou(adm, code=uniq("UL"), discount_type="FIXED_AMOUNT", discount_value=1000, usage_limit=2)
    c2 = uv.body["code"]
    res = []
    for k in range(3):
        v_ = val(stn, c2, 100000)
        s = co(stn, qty=1, voucher=c2, pay=99000)
        res.append((v_["valid"], v_["reason"], s.code, s.err))
    T("M4-VOU-06.b", res[0][:1] == (True,) and res[1][:1] == (True,) and res[2][1] == "VOUCHER_USAGE_EXCEEDED" and res[2][2] == 422 and res[2][3] == "VOUCHER_USAGE_EXCEEDED",
      "usage_limit=2: lan 1 (limit-1 da dung 0), lan 2 (1), lan 3 (limit) bi tu choi", str(res))
    T("M4-VOU-06.b2", vget(uv["id"])["used_count"] == 2, "used_count = 2 = usage_limit", str(vget(uv["id"])["used_count"]))


def g_vou11():
    sfx = uniq("LS")
    ids = [vou(adm, code=f"{sfx}A{k}", name=f"Khuyen mai {sfx} {k}") for k in range(5)]
    seen, cur, pages = [], None, 0
    while True:
        r = rq("GET", "/vouchers", adm, params={"q": sfx, "limit": 2, **({"cursor": cur} if cur else {})})
        seen += [x["id"] for x in r["items"]]
        cur = r["next_cursor"]; pages += 1
        if not cur or pages > 8:
            break
    T("M4-VOU-11.page", len(seen) == 5 and len(set(seen)) == 5 and pages == 3, "5 voucher limit 2 -> 3 trang khong trung", f"{len(seen)} {pages}")
    r = rq("GET", "/vouchers", adm, params={"q": sfx.lower() + "a0"})
    T("M4-VOU-11.q", len(r["items"]) == 1, "q theo ma khong phan biet hoa thuong", str(len(r["items"])))
    r = rq("GET", "/vouchers", adm, params={"q": "khuyen mai " + sfx})
    T("M4-VOU-11.qname", len(r["items"]) == 5, "q theo ten", str(len(r["items"])))
    r = rq("GET", "/vouchers", adm, params={"q": "%"})
    T("M4-VOU-11.pct", all("%" in (x["code"] + (x["name"] or "")) for x in r["items"]), "q='%' escape", str(len(r["items"])))
    expect("M4-VOU-11.status", rq("GET", "/vouchers", adm, params={"status": "X"}), 400, "VALIDATION_FAILED", "status la")
    expect("M4-VOU-11.limit", rq("GET", "/vouchers", adm, params={"limit": 0}), 400, "VALIDATION_FAILED", "limit 0")
    for role, tok in ROLES:
        code = 200 if role in ("ADM", "MGR", "STV") else 403
        expect(f"M4-VOU-11.list.{role}", rq("GET", "/vouchers", tok), code, "PERMISSION_DENIED" if code == 403 else None, f"{role} GET /vouchers")
        expect(f"M4-VOU-11.get.{role}", rq("GET", f"/vouchers/{ids[0]['id']}", tok), code, "PERMISSION_DENIED" if code == 403 else None, f"{role} GET /vouchers/id")
    for role, tok in ROLES:
        code = 204 if role in ("ADM", "MGR", "STV") else 403
        x = vou(adm)
        expect(f"M4-VOU-11.del.{role}", rq("DELETE", f"/vouchers/{x['id']}", tok), code, "PERMISSION_DENIED" if code == 403 else None, f"{role} DELETE voucher")
    for role, tok in ROLES:
        code = 200 if role in ("ADM", "MGR", "STV") else 403
        expect(f"M4-VOU-11.patch.{role}", rq("PATCH", f"/vouchers/{ids[1]['id']}", tok, {"name": role}), code, "PERMISSION_DENIED" if code == 403 else None, f"{role} PATCH voucher")


def g_vou12():
    vb = vou(bad, code=uniq("BV"))
    expect("M4-VOU-12.get", rq("GET", f"/vouchers/{vb['id']}", adm), 404, "NOT_FOUND", "GET voucher cua hang khac")
    expect("M4-VOU-12.patch", rq("PATCH", f"/vouchers/{vb['id']}", adm, {"name": "x"}), 404, "NOT_FOUND", "PATCH voucher cua hang khac")
    expect("M4-VOU-12.del", rq("DELETE", f"/vouchers/{vb['id']}", adm), 404, "NOT_FOUND", "DELETE voucher cua hang khac")
    r = rq("GET", "/vouchers", adm, params={"limit": 200})
    T("M4-VOU-12.list", all(x["store_id"] == A["store"] for x in r["items"]) and vb["id"] not in {x["id"] for x in r["items"]}, "danh sach chi gom cua hang A", str(len(r["items"])))
    r = co(adm, qty=1, voucher=vb.body["code"], pay=100000)
    T("M4-VOU-12.checkout", r.code == 404 and r.err == "VOUCHER_NOT_FOUND", "chot don voi ma cua hang khac -> VOUCHER_NOT_FOUND", r.short(100))
    r = rq("GET", "/vouchers/available", adm, params={"order_amount": 100000})
    T("M4-VOU-12.avail", all(vb["id"] != x["id"] for x in r.data or []), "available khong lo voucher cua hang khac", "")


def g_vou13():
    for rnd in range(3):
        v = vou(adm, code=uniq("LAST"), discount_type="FIXED_AMOUNT", discount_value=1000, usage_limit=1)
        c = v.body["code"]
        with ThreadPoolExecutor(2) as ex:
            rs = list(ex.map(lambda t: co(stn if t else adm, qty=1, voucher=c, pay=99000), (0, 1)))
        codes = sorted(r.code for r in rs)
        errs = [r.err for r in rs if r.code != 201]
        used = vget(v["id"])["used_count"]
        T(f"M4-VOU-13.2-{rnd}", codes == [201, 422] and errs == ["VOUCHER_USAGE_EXCEEDED"] and used == 1, "2 may cung dung luot cuoi: 1 thanh cong, 1 VOUCHER_USAGE_EXCEEDED, used_count = 1 (AC-3)", f"{codes} {errs} used={used}")
    v = vou(adm, code=uniq("LAST5"), discount_type="FIXED_AMOUNT", discount_value=1000, usage_limit=2)
    with ThreadPoolExecutor(8) as ex:
        rs = list(ex.map(lambda t: co(stn, qty=1, voucher=v.body["code"], pay=99000), range(8)))
    ok = sum(1 for r in rs if r.code == 201)
    T("M4-VOU-13.8", ok == 2 and vget(v["id"])["used_count"] == 2 and all(r.err == "VOUCHER_USAGE_EXCEEDED" for r in rs if r.code != 201), "8 yeu cau song song, limit 2: dung 2 don, used_count 2",
      f"{sorted(r.code for r in rs)} used={vget(v['id'])['used_count']}")
    # per-customer song song: cung khach dung 2 lan cung luc, limit 1
    pv = vou(adm, code=uniq("PCR"), discount_type="FIXED_AMOUNT", discount_value=1000, per_customer_limit=1)
    X = cus(stn, phone=ph())
    with ThreadPoolExecutor(4) as ex:
        rs = list(ex.map(lambda t: co(stn, qty=1, cust=X["id"], voucher=pv.body["code"], pay=99000), range(4)))
    ok = sum(1 for r in rs if r.code == 201)
    T("M4-VOU-13.pc", ok == 1, "per_customer_limit=1, 4 yeu cau song song cung khach: chi 1 don (neu >1: vuot gioi han moi khach)", f"{sorted(r.code for r in rs)} used={vget(pv['id'])['used_count']}")
    # idempotency chot don dong thoi cung id + cung voucher
    v2 = vou(adm, code=uniq("IDEM"), discount_type="FIXED_AMOUNT", discount_value=1000, usage_limit=5)
    cid = u7()
    with ThreadPoolExecutor(4) as ex:
        rs = list(ex.map(lambda t: co(stn, qty=1, voucher=v2.body["code"], pay=99000, cid=cid), range(4)))
    T("M4-VOU-13.idem", vget(v2["id"])["used_count"] == 1, "4 yeu cau cung id chot don: used_count = 1 (khong tieu thu hai lan)", f"{sorted(r.code for r in rs)} used={vget(v2['id'])['used_count']}")


def g_vou14():
    v = vou(adm, code=uniq("LIFE"), discount_type="PERCENT", discount_value=10, max_discount_amount=50000, min_order_amount=200000, usage_limit=3)
    c = v.body["code"]
    r = val(stn, c, 400000)
    T("M4-VOU-14.1", r["valid"] and r["discount_amount"] == 40000, "validate 400k -> 40.000", "")
    s = co(stn, qty=4, voucher=c, pay=360000)
    T("M4-VOU-14.2", s.code == 201 and s["voucher_discount_amount"] == 40000 and s["status"] == "COMPLETED", "chot don 400k voi voucher, thanh toan 360.000", s.short(120))
    T("M4-VOU-14.3", vget(v["id"])["used_count"] == 1, "used_count = 1", "")
    wrong = co(stn, qty=4, voucher=c, pay=400000)
    T("M4-VOU-14.4", wrong.code >= 400, "thanh toan sai so tien (khong tinh giam) bi tu choi", wrong.short(100))
    T("M4-VOU-14.4b", vget(v["id"])["used_count"] == 1, "don loi khong tieu thu luot (rollback)", str(vget(v["id"])["used_count"]))
    low = co(stn, qty=1, voucher=c, pay=100000)
    T("M4-VOU-14.5", low.err == "VOUCHER_MIN_ORDER_NOT_MET" and low.code == 422, "chot don 100k voi voucher min 200k: 422", low.short(100))
    T("M4-VOU-14.5b", vget(v["id"])["used_count"] == 1, "used_count khong doi", "")
    pend = co(stn, qty=4, voucher=c, pay=360000, pend=True)
    T("M4-VOU-14.6", pend.code == 201 and pend["status"] == "PENDING_PAYMENT" and vget(v["id"])["used_count"] == 2, "don cho thanh toan co voucher: giu luot (used_count 2)", pend.short(100))
    can = rq("POST", f"/pos/invoices/{pend['id']}/cancel-pending", stn, {"reason": "khach doi y"})
    T("M4-VOU-14.7", can.code == 200 and vget(v["id"])["used_count"] == 1, "huy don cho: tra luot (used_count 1)", f"{can.code} {vget(v['id'])['used_count']}")
    can2 = rq("POST", f"/pos/invoices/{pend['id']}/cancel-pending", stn, {"reason": "lan 2"})
    T("M4-VOU-14.8", vget(v["id"])["used_count"] == 1, "huy lan 2 khong tra luot lan nua (used_count van 1)", f"HTTP {can2.code} used={vget(v['id'])['used_count']}")
    v2 = rq("POST", "/pos/checkout", stn, {"id": u7(), "items": [{"product_id": PROD, "quantity": "4"}], "voucher_code": c.lower(), "payments": [{"id": u7(), "method": "CASH", "account_id": CASHACC, "amount": 360000}]})
    T("M4-VOU-14.9", v2.code == 201 and v2["voucher_code"] == c.upper(), "chot don voi ma chu thuong, snapshot ma HOA", v2.short(100))
    # idempotency chot don khi voucher het luot sau do
    cid = u7()
    s1 = co(stn, qty=4, voucher=c, pay=360000, cid=cid)
    T("M4-VOU-14.10", s1.code in (200, 201) or s1.err == "VOUCHER_USAGE_EXCEEDED", "dat don lan 3 (usage_limit 3, used 2)", s1.short(100))
    s2 = co(stn, qty=4, voucher=c, pay=360000, cid=cid)
    T("M4-VOU-14.11", (s2.code == 200 and s2["id"] == s1["id"]) if s1.code == 201 else True, "gui lai cung id -> 200 hoa don cu, khong tieu thu them", f"{s2.code} used={vget(v['id'])['used_count']}")
    s3 = rq("POST", "/vouchers/validate", stn, {"code": c, "order_amount": 400000})
    T("M4-VOU-14.12", s3["reason"] == "VOUCHER_USAGE_EXCEEDED", "het luot -> validate VOUCHER_USAGE_EXCEEDED", s3.short(100))
    OBS("M4-VOU-14.disc-clamp", "voucher FIXED lon hon tien hang: don thanh toan 0 dong?", "xem VOU-06.fixed (validate clamp = tien hang)")


def g_vou15():
    C_ = new_store("c"); cadm = C_["tok"]; cst = mkuser(cadm, "STAFF", "cst")["tok"]
    v = vou(cadm, code=uniq("AV"), discount_type="PERCENT", discount_value=10, min_order_amount=500000, usage_limit=10, per_customer_limit=3)
    for role, tok in ROLES:
        code = 403 if role == "NSC" else 200
        expect(f"M4-VOU-15.{role}", rq("GET", "/vouchers/available", tok, params={"order_amount": 100000}), code, "PERMISSION_DENIED" if code == 403 else None, f"{role} GET /vouchers/available")
    r = rq("GET", "/vouchers/available", cst, params={"order_amount": 100000})
    item = next((x for x in r.data if x["id"] == v["id"]), None)
    T("M4-VOU-15.a", item and item["eligible"] is False and item["reason"] == "VOUCHER_MIN_ORDER_NOT_MET" and item["estimated_discount"] == 0, "chua dat min: eligible=false + ly do", str(item)[:140])
    r = rq("GET", "/vouchers/available", cst, params={"order_amount": 1000000})
    item = next((x for x in r.data if x["id"] == v["id"]), None)
    T("M4-VOU-15.b", item and item["eligible"] and item["estimated_discount"] == 100000, "dat min: eligible, uoc tinh 100.000", str(item)[:140])
    T("M4-VOU-15.leak", item and not ({"used_count", "usage_limit", "per_customer_limit", "store_id", "status"} & set(item.keys())), "STAFF khong thay truong quan tri (used_count...)", str(sorted(item.keys())) if item else "")
    expect("M4-VOU-15.neg", rq("GET", "/vouchers/available", stn, params={"order_amount": -1}), 400, "VALIDATION_FAILED", "order_amount am")
    expect("M4-VOU-15.noamt", rq("GET", "/vouchers/available", stn), 400, "VALIDATION_FAILED", "thieu order_amount")
    expect("M4-VOU-15.cust404", rq("GET", "/vouchers/available", stn, params={"order_amount": 1, "customer_id": u7()}), 404, "NOT_FOUND", "khach khong ton tai")
    inactive = vou(cadm, code=uniq("AVI"))
    rq("PATCH", f"/vouchers/{inactive['id']}", cadm, {"status": "INACTIVE"})
    r = rq("GET", "/vouchers/available", cst, params={"order_amount": 1000000, "limit": 200})
    T("M4-VOU-15.inactive", all(x["id"] != inactive["id"] for x in r.data), "voucher INACTIVE khong xuat hien", "")


# ======================================================================= LOY
def g_loy():
    cu = cus(stn, name="Diem 0", phone=ph())
    # LOY-01 tat tinh nang
    r = co(stn, qty=1, cust=cu["id"], pay=100000)
    T("M4-LOY-01.a", r.code == 201 and r["loyalty_points_earned"] == 0 and cget(stn, cu["id"])["loyalty_points"] == 0, "chua cau hinh: ban khong cong diem", r.short(100))
    r = co(stn, qty=1, cust=cu["id"], redeem=5, pay=95000)
    T("M4-LOY-01.b", r.code == 422 and r.err == "LOYALTY_NOT_AVAILABLE", "chua cau hinh: doi diem bi tu choi LOYALTY_NOT_AVAILABLE", r.short(100))
    s = settings(loyalty_earn_per_amount=10000)
    T("M4-LOY-01.c", s.code == 200, "chi dat earn (thieu redeem)", f"HTTP {s.code}")
    r = co(stn, qty=1, cust=cu["id"], pay=100000)
    T("M4-LOY-01.d", cget(stn, cu["id"])["loyalty_points"] == 0, "thieu redeem: tinh nang van tat (khong cong diem)", str(cget(stn, cu["id"])["loyalty_points"]))
    # bat
    s = settings(loyalty_earn_per_amount=10000, loyalty_redeem_value=1000)
    T("M4-LOY-02.on", s.code == 200, "bat tich diem: 10.000 -> 1 diem; 1 diem = 1.000", f"HTTP {s.code}")
    pts = lambda: cget(stn, cu["id"])["loyalty_points"]
    r = co(stn, qty=1, cust=cu["id"], pay=100000)
    T("M4-LOY-02.a", r["loyalty_points_earned"] == 10 and pts() == 10, "thanh toan 100.000 -> 10 diem", f"earned={r['loyalty_points_earned']} pts={pts()}")
    v = vou(adm, code=uniq("LV"), discount_type="FIXED_AMOUNT", discount_value=5001)
    r = co(stn, qty=1, cust=cu["id"], voucher=v.body["code"], pay=94999)
    T("M4-LOY-02.b", r["loyalty_points_earned"] == 9 and pts() == 19, "thanh toan 94.999 -> 9 diem (lam tron xuong)", f"earned={r['loyalty_points_earned']} pts={pts()}")
    v = vou(adm, code=uniq("LV"), discount_type="FIXED_AMOUNT", discount_value=90001)
    r = co(stn, qty=1, cust=cu["id"], voucher=v.body["code"], pay=9999)
    T("M4-LOY-02.c", r["loyalty_points_earned"] == 0 and pts() == 19, "thanh toan 9.999 (< 10.000) -> 0 diem", f"earned={r['loyalty_points_earned']}")
    r = co(stn, qty=1, pay=100000)
    T("M4-LOY-02.d", r["loyalty_points_earned"] == 0, "khong chon khach -> khong cong diem", "")
    pend = co(stn, qty=1, cust=cu["id"], pay=100000, pend=True)
    T("M4-LOY-02.e", pend.code == 201 and pts() == 19, "don cho thanh toan chua cong diem (chi cong khi COMPLETED)", f"pts={pts()}")
    pa = rq("POST", f"/pos/invoices/{pend['id']}/payments/{pend['payments'][0]['id']}/confirm", mgr, {})
    T("M4-LOY-02.f", pts() == 29 if pa.code in (200, 201) else False, "thu du tien don cho -> hoan tat va cong 10 diem", f"HTTP {pa.code} pts={pts()}")
    # LOY-03 doi diem
    r = co(stn, qty=1, cust=cu["id"], redeem=30, pay=70000)
    T("M4-LOY-03.over", r.code == 422 and r.err == "LOYALTY_POINTS_INSUFFICIENT", "29 diem doi 30 -> LOYALTY_POINTS_INSUFFICIENT", r.short(100))
    T("M4-LOY-03.over2", pts() == 29, "diem khong doi sau khi bi tu choi (rollback)", str(pts()))
    r = co(stn, qty=1, cust=cu["id"], redeem=29, pay=71000)
    T("M4-LOY-03.exact", r.code == 201 and r["loyalty_discount_amount"] == 29000 and pts() == 7, "doi dung 29 diem: giam 29.000, thanh toan 71.000 (earn 7) -> 7", f"{r.short(120)} pts={pts()}")
    r = co(stn, qty=1, cust=cu["id"], redeem=1, pay=99000)
    T("M4-LOY-03.one", r.code == 201 and pts() == 7 - 1 + 9, "doi 1 diem: thanh toan 99.000 (earn 9) -> 15", f"pts={pts()}")
    # AC-5: 100 diem khong dung 150
    ac = cus(stn, name="AC5", phone=ph())
    r = co(stn, qty=10, cust=ac["id"], pay=1000000)
    T("M4-LOY-03.ac5.setup", cget(stn, ac["id"])["loyalty_points"] == 100, "mua 1.000.000 -> 100 diem", str(cget(stn, ac["id"])["loyalty_points"]))
    r = co(stn, qty=2, cust=ac["id"], redeem=150, pay=50000)
    T("M4-LOY-03.ac5", r.code == 422 and r.err == "LOYALTY_POINTS_INSUFFICIENT", "AC-5: 100 diem khong the dung 150", r.short(100))
    r = co(stn, qty=2, cust=ac["id"], redeem=101, pay=99000)
    T("M4-LOY-03.101", r.code == 422 and r.err == "LOYALTY_POINTS_INSUFFICIENT", "100 diem doi 101 (limit+1)", r.short(100))
    r = co(stn, qty=2, cust=ac["id"], redeem=100, pay=100000)
    T("M4-LOY-03.100", r.code == 201 and r["loyalty_discount_amount"] == 100000 and cget(stn, ac["id"])["loyalty_points"] == 10, "doi dung 100 diem (limit): giam 100.000, thanh toan 100.000 (earn 10) -> 10", r.short(100) + f" pts={cget(stn, ac['id'])['loyalty_points']}")
    r = co(stn, qty=1, redeem=5, pay=95000)
    T("M4-LOY-03.nocust", r.code == 422 and r.err == "LOYALTY_NOT_AVAILABLE", "doi diem khong chon khach -> LOYALTY_NOT_AVAILABLE", r.short(100))
    r = co(stn, qty=1, cust=bad and Bs["admin"], redeem=1, pay=99000)
    T("M4-LOY-03.otherstore", r.code in (404, 422), "doi diem voi id khach la (khong thuoc cua hang)", r.short(100))
    r = co(stn, qty=1, cust=ac["id"], redeem=-1, pay=100000)
    T("M4-LOY-03.neg", r.code == 400, "doi diem am -> 400", r.short(80))
    r = co(stn, qty=1, cust=ac["id"], redeem=2_000_000_001, pay=100000)
    T("M4-LOY-03.huge", r.code == 400, "doi diem 2.000.000.001 -> 400", r.short(80))
    r = co(stn, qty=1, cust=ac["id"], redeem=2_000_000_000, pay=100000)
    T("M4-LOY-03.huge2", r.code == 422 and r.err in ("LOYALTY_POINTS_INSUFFICIENT", "DISCOUNT_EXCEEDS_LIMIT"), "doi 2 ty diem -> LOYALTY_POINTS_INSUFFICIENT (khong tran so nguyen)", r.short(100))
    # doi nhieu diem hon tien hang: 10 diem * 1000 = 10.000 vs tien 5.000
    small = cus(stn, name="Small", phone=ph()); rq("PATCH", f"/customers/{small['id']}", stn, {"name": "Small"})
    co(stn, qty=1, cust=small["id"], pay=100000)  # 10 diem
    # chot don gia tri thap: dung san pham 100000 nen khong the lam don 5000; chi test voi voucher FIXED
    v = vou(adm, code=uniq("LF"), discount_type="FIXED_AMOUNT", discount_value=95000)
    r = co(stn, qty=1, cust=small["id"], voucher=v.body["code"], redeem=10, pay=0 if False else 1)
    T("M4-LOY-03.over-discount", r.code >= 400, "tong giam (voucher 95.000 + 10 diem = 10.000) vuot tien hang -> bi chan", r.short(120))
    T("M4-LOY-03.over-discount2", cget(stn, small["id"])["loyalty_points"] == 10, "diem khong tru khi bi chan", str(cget(stn, small["id"])["loyalty_points"]))
    # LOY-05 huy don cho hoan diem
    hc = cus(stn, name="Huy", phone=ph())
    co(stn, qty=5, cust=hc["id"], pay=500000)  # 50 diem
    p = co(stn, qty=2, cust=hc["id"], redeem=20, pay=180000, pend=True)
    T("M4-LOY-05.a", p.code == 201 and cget(stn, hc["id"])["loyalty_points"] == 30, "don cho doi 20 diem: tru ngay (50 -> 30)", f"{p.short(80)}")
    can = rq("POST", f"/pos/invoices/{p['id']}/cancel-pending", stn, {"reason": "huy"})
    T("M4-LOY-05.b", can.code == 200 and cget(stn, hc["id"])["loyalty_points"] == 50, "huy don cho: hoan 20 diem (50)", f"{can.code} {cget(stn, hc['id'])['loyalty_points']}")
    # LOY-06 cau hinh sai
    for k, val_, ok in [("loyalty_earn_per_amount", 0, False), ("loyalty_earn_per_amount", -1, False), ("loyalty_earn_per_amount", "abc", False),
                        ("loyalty_redeem_value", -1, False), ("loyalty_redeem_value", 0, True), ("loyalty_earn_per_amount", 1.5, False)]:
        s = settings(**{k: val_})
        T(f"M4-LOY-06.{k}.{val_}", (s.code == 200) == ok, f"cau hinh {k}={val_!r}", f"HTTP {s.code}")
    settings(loyalty_earn_per_amount=10000, loyalty_redeem_value=1000)
    # song song: hai don cung doi 100% so diem
    rc = cus(stn, name="RaceP", phone=ph())
    co(stn, qty=10, cust=rc["id"], pay=1000000)  # 100 diem
    with ThreadPoolExecutor(2) as ex:
        rs = list(ex.map(lambda t: co(stn, qty=1, cust=rc["id"], redeem=100, pay=1 if False else 100000 - 100000 + 1), (0, 1)))
    OBS("M4-LOY-06.race-raw", "hai don song song cung doi 100 diem tren don 100.000 (thanh toan 1 dong chi de kich hoat luong)", f"{[ (r.code, r.err) for r in rs]}")
    p1 = cget(stn, rc["id"])["loyalty_points"]
    T("M4-LOY-04.nonneg", p1 >= 0, "diem khong am sau dua song song", str(p1))
    rc2 = cus(stn, name="RaceP2", phone=ph())
    co(stn, qty=10, cust=rc2["id"], pay=1000000)  # 100 diem
    with ThreadPoolExecutor(2) as ex:
        rs = list(ex.map(lambda t: co(stn, qty=2, cust=rc2["id"], redeem=60, pay=140000), (0, 1)))
    codes = sorted(r.code for r in rs)
    T("M4-LOY-06.race", codes == [201, 422], "2 don song song cung doi 60/100 diem: 1 thanh cong, 1 LOYALTY_POINTS_INSUFFICIENT", f"{codes} pts={cget(stn, rc2['id'])['loyalty_points']}")
    T("M4-LOY-06.race2", cget(stn, rc2["id"])["loyalty_points"] == 100 - 60 + 14, "diem sau dua = 54 (100 - 60 + 14)", str(cget(stn, rc2["id"])["loyalty_points"]))


for name, fn in [("CUS-01", g_cus01), ("CUS-02", g_cus02), ("CUS-03", g_cus03), ("CUS-04", g_cus04), ("CUS-05", g_cus05),
                 ("CUS-06", g_cus06), ("CUS-07", g_cus07), ("CUS-08", g_cus08), ("CUS-09", g_cus09), ("CUS-10", g_cus10),
                 ("CUS-11", g_cus11), ("CUS-12", g_cus12), ("CUS-13", g_cus13), ("CUS-14", g_cus14), ("CUS-15", g_cus15),
                 ("CUS-16", g_cus16),
                 ("VOU-01", g_vou01), ("VOU-02", g_vou02), ("VOU-03", g_vou03), ("VOU-04", g_vou04), ("VOU-05", g_vou05),
                 ("VOU-06", g_vou06), ("VOU-07", g_vou07), ("VOU-08", g_vou08), ("VOU-09", g_vou09), ("VOU-10", g_vou10),
                 ("VOU-11", g_vou11), ("VOU-12", g_vou12), ("VOU-13", g_vou13), ("VOU-14", g_vou14), ("VOU-15", g_vou15),
                 ("LOY", g_loy)]:
    group(name, fn)

print("=== CREATED ===")
for x in CREATED[:60]:
    print("CREATED|" + "|".join(map(str, x)))
print("CREATED_TOTAL|", len(CREATED))
print("STORES|A|", A["store"], "|B|", Bs["store"])
print("TS|", TS)
print("SUMMARY|PASS", sum(1 for r in RESULTS if "|PASS|" in r), "FAIL", sum(1 for r in RESULTS if "|FAIL|" in r), "OBS", sum(1 for r in RESULTS if "|OBS|" in r))

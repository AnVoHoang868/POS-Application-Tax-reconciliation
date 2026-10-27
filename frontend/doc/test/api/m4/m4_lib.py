# Thu vien dung chung cho script API M4. Chay trong container postax-backend (python, httpx):
#   docker exec -i postax-backend python - < m3_api.py
# Script nay duoc ghep vao dau m3_api.py boi run_m3.sh (cat m3_lib.py m3_api.py).
import httpx, json, time, uuid, sys, traceback, threading
from decimal import Decimal
from app.core.ids import new_uuid7

B = "http://localhost:8000/api/v1"
C = httpx.Client(timeout=60)
TS = int(time.time())
PW = "QaM4Check2026"
RESULTS = []
CREATED = []   # (loai, ten, id) de ghi QA-DATA-LOG


class Resp:
    def __init__(self, r):
        self.r = r
        self.code = r.status_code
        try:
            self.j = r.json()
        except Exception:
            self.j = {}
        self.data = self.j.get("data") if isinstance(self.j, dict) else None
        err = (self.j.get("error") if isinstance(self.j, dict) else None) or {}
        self.err = err.get("code") if isinstance(err, dict) else None
        self.details = err.get("details") if isinstance(err, dict) else None

    def __getitem__(self, k):
        return (self.data or {}).get(k)

    def short(self, n=170):
        s = json.dumps(self.j, ensure_ascii=False)
        return s[:n]


def rq(method, path, tok=None, body=None, params=None):
    h = {}
    if tok:
        h["Authorization"] = "Bearer " + tok
    r = C.request(method, B + path, headers=h, json=body, params=params)
    return Resp(r)


def u7():
    return str(new_uuid7())


def rec(tid, status, desc, info=""):
    line = f"{tid}|{status}|{desc}|{info}".replace("\n", " ")
    RESULTS.append(line)
    print(line, flush=True)


def T(tid, cond, desc, info=""):
    rec(tid, "PASS" if cond else "FAIL", desc, info)
    return bool(cond)


def OBS(tid, desc, info=""):
    rec(tid, "OBS", desc, info)


def expect(tid, resp, code, err=None, desc="", extra=True):
    ok = resp.code == code and (err is None or resp.err == err) and extra
    rec(tid, "PASS" if ok else "FAIL", f"{desc} (mong {code}{'/' + err if err else ''})",
        f"HTTP {resp.code} err={resp.err} {'' if ok else resp.short()}")
    return ok


_seq = [0]


def uniq(p):
    _seq[0] += 1
    return f"{p}{TS % 100000}x{_seq[0]}"


def new_store(label):
    r = rq("POST", "/auth/register-store", None, {
        "store_name": f"qa-test-m4 {label} {TS}", "admin_name": f"QA M4 {label}",
        "email": f"qa-test-m4-{label}-{TS}@example.com", "password": PW})
    assert r.code == 201, r.short()
    tok = r["access_token"]
    CREATED.append(("store", f"qa-test-m4 {label} {TS}", r["user"]["store_id"]))
    CREATED.append(("user ADMIN", f"qa-test-m4-{label}-{TS}@example.com", r["user"]["id"]))
    return {"tok": tok, "store": r["user"]["store_id"], "admin": r["user"]["id"]}


def mkuser(adm, role, label, grant=None, revoke=None):
    em = f"qa-test-m4-{label}-{TS}@example.com"
    body = {"full_name": f"QA M4 {label}", "email": em, "username": f"qa-test-m4-{label}-{TS}",
            "role": role, "password": "Temp12345"}
    if grant or revoke:
        body["permissions"] = {"grant": grant or [], "revoke": revoke or []}
    r = rq("POST", "/users", adm, body)
    assert r.code == 201, r.short()
    uid = r["id"]
    CREATED.append((f"user {role}", em, uid))
    l = rq("POST", "/auth/login", None, {"email": em, "password": "Temp12345"})
    t = l["access_token"]
    ch = rq("POST", "/auth/change-password", t, {"current_password": "Temp12345", "new_password": PW + "z"})
    assert ch.code == 200, ch.short()
    return {"tok": ch["access_token"], "id": uid, "email": em}


def mkacct(adm, name, bal=0, typ="CASH", allow_neg=False):
    body = {"name": name, "account_type": typ, "opening_balance": bal, "allow_negative": allow_neg}
    if typ == "BANK":
        body.update(bank_code="MB", bank_name="MB", account_number=str(uuid.uuid4().int)[:12], account_holder="QA")
    r = rq("POST", "/accounts", adm, body)
    assert r.code == 201, r.short()
    CREATED.append(("account " + typ, name, r["id"]))
    return r["id"]


def mkprod(tok, name=None, **kw):
    body = {"name": name or uniq("QA M4 SP "), "sku": uniq("M4"), "selling_price": kw.pop("selling_price", 150000)}
    body.update(kw)
    r = rq("POST", "/products", tok, body)
    assert r.code == 201, r.short()
    CREATED.append(("product", body["sku"], r["id"]))
    return r["id"]


def mksup(tok, name=None):
    r = rq("POST", "/suppliers", tok, {"name": name or uniq("QA M4 NCC ")})
    assert r.code == 201, r.short()
    CREATED.append(("supplier", r["name"], r["id"]))
    return r["id"]


def line(pid, qty, price, batch=None, exp=None):
    d = {"product_id": pid, "quantity": qty, "unit_price": price}
    if batch is not None:
        d["batch_code"] = batch
    if exp is not None:
        d["expiry_date"] = exp
    return d


def rcpt(tok, sup, lines, paid=0, acct=None, rid=None, **kw):
    body = {"id": rid or u7(), "supplier_id": sup, "lines": lines, "paid_amount": paid}
    if acct:
        body["account_id"] = acct
    body.update(kw)
    r = rq("POST", "/import-receipts", tok, body)
    r.rid = body["id"]
    if r.code in (200, 201):
        CREATED.append(("import receipt", r["receipt_code"], r["id"]))
    return r


def prod(tok, pid):
    r = rq("GET", f"/products/{pid}", tok)
    return r.data


def stock(tok, pid):
    return Decimal(prod(tok, pid)["stock_quantity"])


def avg(tok, pid):
    return prod(tok, pid)["average_cost"]


def bal(tok, aid):
    return rq("GET", f"/accounts/{aid}", tok)["current_balance"]


def sup_debt(tok, sid):
    return rq("GET", f"/suppliers/{sid}", tok)["current_debt"]


def moves(tok, pid):
    r = rq("GET", f"/products/{pid}/stock-movements", tok, params={"limit": 200})
    return r.data["items"] if isinstance(r.data, dict) and "items" in r.data else r.data


def batches(tok, pid):
    return rq("GET", f"/products/{pid}/batches", tok).data


def txns(tok, aid):
    r = rq("GET", f"/accounts/{aid}/transactions", tok, params={"limit": 200})
    return r.data["items"] if isinstance(r.data, dict) and "items" in r.data else r.data


def days(n):
    import datetime
    return (datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(days=n))


def iso(dt):
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def dstr(n):
    import datetime
    return (datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=7))).date()
            + datetime.timedelta(days=n)).isoformat()


def group(name, fn):
    print(f"=== {name} ===", flush=True)
    try:
        fn()
    except Exception as e:
        rec(f"{name}-EXC", "FAIL", "script gap ngoai le", repr(e)[:200] + " " + traceback.format_exc()[-300:].replace("\n", " "))

# Seed du lieu cho kiem tra giao dien M4: cua hang ui, vai tro ADM/MGR/STN/STC, khach, voucher, 1 hoa don co khach
A = new_store("ui")
adm = A["tok"]
mgr = mkuser(adm, "MANAGER", "uimgr")
stn = mkuser(adm, "STAFF", "uistn")
stc = mkuser(adm, "STAFF", "uistc", grant=["customer.manage"])
print("USERS", A["store"], f"admin=qa-test-m4-ui-{TS}@example.com", mgr["email"], stn["email"], stc["email"])
for i, (n, p) in enumerate([("Nguyễn Văn An", "0912000001"), ("Trần Thị Bích", "0912000002"), ("Lê Hoàng Cường", "0912000003"), ("Phạm Minh Đức", "0912000004"), ("Võ Thị Én", "0912000005"), ("Đặng Quốc Phong", "0912000006")]):
    r = rq("POST", "/customers", adm, {"id": u7(), "name": n + f" QA{TS % 1000}", "phone": p[:-1] + str(i + 1)}); CREATED.append(("customer", n, r["id"]))
    print("C", r.code, r.data and r.data["phone"])
settings = rq("PUT", "/store/settings", adm, {"loyalty_earn_per_amount": 10000, "loyalty_redeem_value": 1000}); print("settings", settings.code)
SUP = mksup(adm); CASH = mkacct(adm, "UI cash", 0); P = mkprod(adm, selling_price=100000)
rcpt(adm, SUP, [line(P, 50, 10000)], paid=0)
cl = rq("GET", "/customers", adm, params={"q": "0912000001"}).data["items"][0]
rq("POST", "/pos/checkout", adm, {"id": u7(), "customer_id": cl["id"], "items": [{"product_id": P, "quantity": "3"}], "payments": [{"id": u7(), "method": "CASH", "account_id": CASH, "amount": 300000}]})
now = days(0)
for code, kw in [("GIAM10", dict(discount_type="PERCENT", discount_value=10, max_discount_amount=50000, min_order_amount=200000, usage_limit=100)),
                 ("GIAM20K", dict(discount_type="FIXED_AMOUNT", discount_value=20000)),
                 ("HETHAN", dict(start_date=iso(days(-30)), end_date=iso(days(-1)))),
                 ("TAMNGUNG", dict(discount_type="PERCENT", discount_value=5))]:
    body = dict(code=code, name="UI " + code, discount_type="PERCENT", discount_value=10, start_date=iso(days(-1)), end_date=iso(days(30)))
    body.update(kw)
    r = rq("POST", "/vouchers", adm, body); CREATED.append(("voucher", code, r["id"])); print("V", code, r.code)
    if code == "TAMNGUNG":
        rq("PATCH", f"/vouchers/{r['id']}", adm, {"status": "INACTIVE"})
print("CREATED_TOTAL", len(CREATED), "TS", TS)
for x in CREATED:
    print("CREATED|" + "|".join(map(str, x)))

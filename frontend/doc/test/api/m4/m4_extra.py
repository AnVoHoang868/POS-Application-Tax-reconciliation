# Bo sung M4: ro ri lich su hoa don khach cho STAFF; ghep sau m4_lib.py
A = new_store("x")
adm = A["tok"]
stn = mkuser(adm, "STAFF", "xstn")["tok"]
stn2 = mkuser(adm, "STAFF", "xstn2")["tok"]
SUP = mksup(adm); CASH = mkacct(adm, "QA M4 x cash", 0)
P = mkprod(adm, selling_price=100000)
rcpt(adm, SUP, [line(P, 50, 10000)], paid=0)
c = rq("POST", "/customers", stn, {"id": u7(), "name": "KH ro ri", "phone": "0900" + str(TS)[-6:]})
CREATED.append(("customer", "KH ro ri", c["id"]))
inv = rq("POST", "/pos/checkout", adm, {"id": u7(), "customer_id": c["id"], "items": [{"product_id": P, "quantity": "2"}], "payments": [{"id": u7(), "method": "CASH", "account_id": CASH, "amount": 200000}]})
print("INV", inv.code)
g = rq("GET", f"/pos/invoices/{inv['id']}", stn)
print("M4-XSEC-01|OBS|STAFF xem hoa don do ADM lap qua /pos/invoices/{id}|HTTP", g.code, g.err)
l = rq("GET", "/pos/invoices", stn)
print("M4-XSEC-02|OBS|STAFF /pos/invoices thay hoa don cua ADM|", [i["id"] for i in (l.data or {}).get("items", [])] == [], len((l.data or {}).get("items", [])))
h = rq("GET", f"/customers/{c['id']}/invoices", stn2)
print("M4-XSEC-03|OBS|STAFF khac xem /customers/{id}/invoices thay hoa don cua ADM|HTTP", h.code, [(i["code"], i["total_amount"], i["status"]) for i in (h.data or {}).get("items", [])])
d = rq("GET", f"/customers/{c['id']}", stn2)
print("M4-XSEC-04|OBS|STAFF xem order_count/total_spent (tong doanh thu khach)|", d["order_count"], d["total_spent"])

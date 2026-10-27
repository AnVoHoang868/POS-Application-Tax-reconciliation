# Seed du lieu cho kiem thu UI M3 (cua hang rieng "ui"). Ghep sau m3_lib.py.
U = new_store("ui"); t = U["tok"]
print("UI_ADMIN_EMAIL", f"qa-test-m3-ui-{TS}@example.com")
mg = mkuser(t, "MANAGER", "uimgr"); st = mkuser(t, "STAFF", "uistn"); su = mkuser(t, "STAFF", "uistu", grant=["import.create"])
print("UI_MGR", mg["email"]); print("UI_STN", st["email"]); print("UI_STU", su["email"]); print("PW_ADMIN", PW, "PW_OTHERS", PW + "z")
cash = mkacct(t, "UI Tien mat", 2_000_000); bank = mkacct(t, "UI Ngan hang nho", 100_000, "BANK")
s1 = mksup(t, "UI NCC Alpha"); s2 = mksup(t, "UI NCC Beta")
p1 = mkprod(t, "UI Sua tuoi", purchase_price=80_000, barcode=f"8930{TS}")
p2 = mkprod(t, "UI Banh co han", track_expiry=True)
rcpt(t, s1, [line(p1, 10, 80_000)], paid=0)
print("SEED", json.dumps({"cash": cash, "bank": bank, "s1": s1, "s2": s2, "p1": p1, "p2": p2}))
for c in CREATED: print("CREATED|" + "|".join(map(str, c)))

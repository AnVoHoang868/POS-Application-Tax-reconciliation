"""M10 - nhập sao kê, tự khớp, xử lý sai lệch, rà soát xác nhận thủ công (nghiệm thu roadmap 6.10)."""
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient

from app.core.ids import new_uuid7
from tests.helpers import db_execute
from tests.m3_helpers import create_staff, register_admin
from tests.pos.pos_helpers import (
    API as POS, assert_pos_invariants, balance_of, code_of, get_invoice, make_product, new_shop, pay,
)
from tests.reconciliation.m10_helpers import (
    API, bank_rows, csv_file, import_file, imported, ledger_count, line, only_result, resolve, results,
    transfer_invoice, transfer_of,
)


async def shop_with_invoice(client, price: int = 379_000, cash: int = 100_000):
    """Hóa đơn 379.000: 100.000 tiền mặt đã thu, 279.000 chờ chuyển khoản."""
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=price)
    invoice = await transfer_invoice(client, shop, product, price, cash=cash)
    return shop, invoice, transfer_of(invoice)


async def other_income_category(client, headers) -> dict:
    res = await client.post("/api/v1/expense-categories", headers=headers, json={
        "name": f"Thu khác {uuid.uuid4().hex[:6]}", "type": "OTHER_INCOME", "is_tax_deductible": False})
    assert res.status_code == 201, res.text
    return res.json()


# ------------------------------------------------------------------ nghiệm thu 1, 6, 7: khớp đủ, xem trước, nhập lại
async def test_exact_transfer_confirms_payment_and_completes_invoice(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    code = transfer["transfer_code"]
    content = csv_file(
        line(279_000, f"MBVCB.99. {code[:4].lower()} {code[4:]} khách chuyển khoản", balance=279_000),
        line(debit=50_000, content="Phí thường niên", balance=229_000))

    preview = await import_file(client, shop["admin"], shop["bank"], content, dry_run=True)
    assert preview.status_code == 200, preview.text
    assert preview.json()["results"]["matched"] == 1 and preview.json()["dry_run"] is True
    assert await bank_rows(shop["store_id"]) == 0  # dry run writes nothing
    assert (await get_invoice(client, shop["admin"], invoice["id"]))["status"] == "PENDING_PAYMENT"

    batch = str(new_uuid7())
    done = await import_file(client, shop["admin"], shop["bank"], content, batch=batch)
    summary = done.json()
    assert (summary["total_rows"], summary["credit_rows"], summary["debit_rows"], summary["new_rows"],
            summary["duplicate_rows"], summary["statement_end_balance"]) == (2, 1, 1, 2, 0, 229_000)
    assert summary["results"] == {"matched": 1, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0, "unmatched": 0}

    paid = await get_invoice(client, shop["admin"], invoice["id"])
    payment = transfer_of(paid)
    assert paid["status"] == "COMPLETED"
    assert (payment["status"], payment["confirmation_source"]) == ("CONFIRMED", "BANK_MATCH")
    assert await ledger_count(shop["bank"], "PAYMENT_IN") == 1
    assert await balance_of(client, shop["admin"], shop["bank"]) == 279_000  # the debit line never moves the book
    rec = await only_result(client, shop["admin"])
    assert (rec["result"], rec["processing_status"], rec["difference_amount"]) == ("MATCHED", "RESOLVED", 0)

    again = await import_file(client, shop["admin"], shop["bank"], content, batch=batch)  # same batch resent
    assert again.json() == summary
    overlap = await import_file(client, shop["admin"], shop["bank"], content)  # same file, new batch
    assert (overlap.json()["new_rows"], overlap.json()["duplicate_rows"]) == (0, 2)
    assert await bank_rows(shop["store_id"]) == 2
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 2: chuyển thiếu
async def test_underpaid_stays_pending_then_remainder_is_collected(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    await imported(client, shop["admin"], shop["bank"], line(259_000, transfer["transfer_code"]))

    rec = await only_result(client, shop["admin"])
    assert (rec["result"], rec["processing_status"], rec["difference_amount"]) == ("UNDERPAID", "UNHANDLED", -20_000)
    pending = await get_invoice(client, shop["admin"], invoice["id"])
    assert pending["status"] == "PENDING_PAYMENT" and transfer_of(pending)["status"] == "PENDING"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 0

    res = await resolve(client, shop["admin"], rec["id"], "COLLECT_REMAINDER")
    assert res.status_code == 200, res.text
    assert res.json()["reconciliation"]["result"] == "MATCHED"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 259_000

    rest = await client.post(f"{POS}/invoices/{invoice['id']}/payments", headers=shop["staff"],
                             json=pay("CASH", shop["cash"], 20_000))
    assert rest.status_code in (200, 201), rest.text
    assert rest.json()["status"] == "COMPLETED"
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 2, 12: chuyển thừa
async def test_overpaid_confirms_expected_amount_and_keeps_excess_out_of_the_book(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    await imported(client, shop["admin"], shop["bank"], line(300_000, transfer["transfer_code"]))

    rec = await only_result(client, shop["admin"])
    assert (rec["result"], rec["processing_status"], rec["difference_amount"]) == ("OVERPAID", "UNHANDLED", 21_000)
    assert (await get_invoice(client, shop["admin"], invoice["id"]))["status"] == "COMPLETED"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 279_000

    category = await other_income_category(client, shop["admin"])
    missing = await resolve(client, shop["admin"], rec["id"], "RECORD_OTHER_INCOME")
    assert missing.status_code == 400 and code_of(missing) == "VALIDATION_FAILED"
    res = await resolve(client, shop["admin"], rec["id"], "RECORD_OTHER_INCOME", category_id=category["id"])
    assert res.status_code == 200, res.text
    out = res.json()["reconciliation"]
    assert out["processing_status"] == "RESOLVED" and out["expense_id"] and res.json()["allowed_actions"] == []
    assert await balance_of(client, shop["admin"], shop["bank"]) == 300_000  # only the 21.000 excess was added

    twice = await resolve(client, shop["admin"], rec["id"], "REFUND_CUSTOMER")
    assert twice.status_code == 409 and code_of(twice) == "RECONCILIATION_ALREADY_RESOLVED"
    history = await db_execute(
        "SELECT count(*) FROM audit_logs WHERE target_id = :i AND action_type = 'RESOLVE'", i=rec["id"])
    assert history[0][0] == 1
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 3, 11: xác nhận thủ công
async def test_manual_confirmation_is_cross_checked_without_a_second_ledger_row(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    confirm = await client.post(f"{POS}/invoices/{invoice['id']}/payments/{transfer['id']}/confirm",
                                headers=shop["admin"], json={"note": "Khách đưa màn hình"})
    assert confirm.json()["status"] == "COMPLETED"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 279_000

    listed = await client.get(f"{API}/unverified-payments", headers=shop["admin"])
    assert listed.json()["total"] == 0  # still inside the 48 hours of grace
    await db_execute("UPDATE invoice_payments SET confirmed_at = now() - interval '49 hours' WHERE id = :p",
                     p=transfer["id"])
    listed = await client.get(f"{API}/unverified-payments", headers=shop["admin"])
    row = listed.json()["items"][0]
    assert (listed.json()["total"], listed.json()["total_amount"]) == (1, 279_000)
    assert (row["payment_id"], row["invoice_code"], row["hours_waiting"]) == (transfer["id"], invoice["invoice_code"], 49)
    assert (await client.get(f"{API}/dashboard", headers=shop["admin"])).json()["unverified_payment_count"] == 1

    await imported(client, shop["admin"], shop["bank"], line(279_000, transfer["transfer_code"]))
    rec = await only_result(client, shop["admin"])
    assert (rec["result"], rec["processing_status"]) == ("MANUAL_CONFIRMED", "RESOLVED")
    assert await ledger_count(shop["bank"], "PAYMENT_IN") == 1
    assert await balance_of(client, shop["admin"], shop["bank"]) == 279_000
    assert (await client.get(f"{API}/unverified-payments", headers=shop["admin"])).json()["total"] == 0


async def test_manual_confirmation_with_less_money_than_confirmed_stays_under_review(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    await client.post(f"{POS}/invoices/{invoice['id']}/payments/{transfer['id']}/confirm", headers=shop["admin"])
    await db_execute("UPDATE invoice_payments SET confirmed_at = now() - interval '49 hours' WHERE id = :p",
                     p=transfer["id"])
    await imported(client, shop["admin"], shop["bank"], line(259_000, transfer["transfer_code"]))

    rec = await only_result(client, shop["admin"])
    assert (rec["result"], rec["discrepancy_reason"], rec["processing_status"]) == (
        "UNDERPAID", "MANUAL_CONFIRMED_SHORT", "UNHANDLED")
    detail = (await client.get(f"{API}/{rec['id']}", headers=shop["admin"])).json()
    assert detail["allowed_actions"] == ["CLASSIFY_NON_REVENUE"]  # the full 279.000 is already in the book
    assert await balance_of(client, shop["admin"], shop["bank"]) == 279_000
    assert (await client.get(f"{API}/unverified-payments", headers=shop["admin"])).json()["total"] == 1


# ------------------------------------------------------------------ nghiệm thu 4: tiền về sau khi đơn hết hạn
async def test_money_for_an_expired_invoice_never_revives_it(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    await db_execute("UPDATE invoices SET pending_expires_at = now() - interval '1 minute' WHERE id = :i",
                     i=invoice["id"])
    await imported(client, shop["admin"], shop["bank"], line(279_000, transfer["transfer_code"]))

    rec = await only_result(client, shop["admin"])
    assert (rec["result"], rec["discrepancy_reason"], rec["payment_id"]) == (
        "UNMATCHED", "EXPIRED_PAYMENT", transfer["id"])
    assert (await get_invoice(client, shop["admin"], invoice["id"]))["status"] == "CANCELLED"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 0

    late = await resolve(client, shop["admin"], rec["id"], "MATCH_TO_PAYMENT", payment_id=transfer["id"])
    assert late.status_code == 409 and code_of(late) == "PAYMENT_NOT_PENDING"
    refund = await resolve(client, shop["admin"], rec["id"], "REFUND_CUSTOMER")
    assert refund.status_code == 200 and refund.json()["reconciliation"]["processing_status"] == "RESOLVED"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 0  # refund is paid outside, nothing to post


# ------------------------------------------------------------------ nghiệm thu 5: mã của đơn này, số tiền của đơn kia
async def test_amount_is_compared_with_the_payment_named_in_the_content(client: AsyncClient):
    shop = await new_shop(client)
    product_a = await make_product(client, shop["admin"], price=100_000)
    product_b = await make_product(client, shop["admin"], price=150_000)
    first = transfer_of(await transfer_invoice(client, shop, product_a, 100_000))
    second = await transfer_invoice(client, shop, product_b, 150_000)

    await imported(client, shop["admin"], shop["bank"],
                   line(150_000, first["transfer_code"]),  # amount of the second, code of the first
                   line(100_000, first["transfer_code"]))  # the same code used twice
    by_amount = {i["amount"]: i["reconciliation"] for i in await results(client, shop["admin"])}
    assert (by_amount[150_000]["result"], by_amount[150_000]["payment_id"]) == ("OVERPAID", first["id"])
    assert (by_amount[100_000]["result"], by_amount[100_000]["discrepancy_reason"]) == (
        "UNMATCHED", "PAYMENT_ALREADY_MATCHED")
    assert (await get_invoice(client, shop["admin"], second["id"]))["status"] == "PENDING_PAYMENT"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 100_000


# ------------------------------------------------------------------ không có mã: gợi ý, khớp tay, phân loại
async def test_transfer_without_code_is_suggested_then_matched_by_hand(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    await imported(client, shop["admin"], shop["bank"],
                   line(279_000, "Nguyen Van A chuyen tien"), line(5_000_000, "Chu chuyen von"))
    by_amount = {i["amount"]: i["reconciliation"] for i in await results(client, shop["admin"], result="UNMATCHED")}
    assert by_amount[279_000]["discrepancy_reason"] == "NO_TRANSFER_CODE"

    detail = (await client.get(f"{API}/{by_amount[279_000]['id']}", headers=shop["admin"])).json()
    assert [s["id"] for s in detail["suggestions"]] == [transfer["id"]]
    assert "MATCH_TO_PAYMENT" in detail["allowed_actions"] and "COLLECT_REMAINDER" not in detail["allowed_actions"]
    assert (await get_invoice(client, shop["admin"], invoice["id"]))["status"] == "PENDING_PAYMENT"  # no auto match

    wrong = await resolve(client, shop["admin"], by_amount[279_000]["id"], "COLLECT_REMAINDER")
    assert wrong.status_code == 422 and code_of(wrong) == "RESOLUTION_NOT_ALLOWED"
    matched = await resolve(client, shop["admin"], by_amount[279_000]["id"], "MATCH_TO_PAYMENT",
                            payment_id=transfer["id"])
    assert matched.status_code == 200, matched.text
    assert (matched.json()["reconciliation"]["result"], matched.json()["payment"]["status"]) == ("MATCHED", "CONFIRMED")
    assert (await get_invoice(client, shop["admin"], invoice["id"]))["status"] == "COMPLETED"

    capital = by_amount[5_000_000]["id"]
    no_reason = await resolve(client, shop["admin"], capital, "CLASSIFY_NON_REVENUE")
    assert no_reason.status_code == 400 and code_of(no_reason) == "VALIDATION_FAILED"
    no_note = await client.post(f"{API}/{capital}/resolve", headers=shop["admin"],
                                json={"action": "CLASSIFY_NON_REVENUE", "non_revenue_reason": "OWNER_CAPITAL"})
    assert no_note.status_code == 400
    classified = await resolve(client, shop["admin"], capital, "CLASSIFY_NON_REVENUE",
                               non_revenue_reason="OWNER_CAPITAL")
    assert classified.json()["reconciliation"]["non_revenue_reason"] == "OWNER_CAPITAL"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 279_000  # owner capital is not posted
    dashboard = (await client.get(f"{API}/dashboard", headers=shop["admin"])).json()
    assert (dashboard["pending_count"], dashboard["pending_amount"]) == (0, 0)
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 9: số dư theo sao kê chỉ để so sánh
async def test_manual_line_and_statement_balance_never_change_the_book(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    body = {"id": str(new_uuid7()), "account_id": shop["bank"]["id"], "amount": 279_000,
            "transaction_type": "CREDIT", "transaction_time": datetime.now(timezone.utc).isoformat(),
            "description": f"CK {transfer['transfer_code']}"}
    created = await client.post("/api/v1/bank-transactions", headers=shop["admin"], json=body)
    assert created.status_code == 201 and created.json()["reconciliation"]["result"] == "MATCHED"
    resent = await client.post("/api/v1/bank-transactions", headers=shop["admin"], json=body)
    assert resent.status_code == 200 and resent.json()["id"] == body["id"]
    changed = await client.post("/api/v1/bank-transactions", headers=shop["admin"], json={**body, "amount": 1})
    assert changed.status_code == 409 and code_of(changed) == "DUPLICATE_REQUEST"

    later = datetime.now(timezone.utc) + timedelta(minutes=5)
    await imported(client, shop["admin"], shop["bank"],
                   line(debit=30_000, content="Rut tien", balance=1_249_000, when=later))
    check = (await client.get(f"{API}/dashboard", headers=shop["admin"])).json()["accounts"][0]
    assert (check["book_balance"], check["statement_balance"], check["difference"]) == (279_000, 1_249_000, 970_000)
    assert await balance_of(client, shop["admin"], shop["bank"]) == 279_000
    lines = await client.get("/api/v1/bank-transactions", headers=shop["admin"], params={"transaction_type": "DEBIT"})
    assert [(i["amount"], i["reconciliation"]) for i in lines.json()["items"]] == [(30_000, None)]


# ------------------------------------------------------------------ nghiệm thu 8: tệp và cột
async def test_file_checks_and_column_mapping(client: AsyncClient):
    shop = await new_shop(client, with_staff=False)
    admin, bank = shop["admin"], shop["bank"]

    cash = await import_file(client, admin, shop["cash"], csv_file(line(1_000, "x")))
    assert cash.status_code == 422 and code_of(cash) == "IMPORT_ACCOUNT_NOT_BANK"
    pdf = await import_file(client, admin, bank, b"%PDF-1.4", filename="saoke.pdf")
    assert pdf.status_code == 422 and code_of(pdf) == "IMPORT_FILE_INVALID"
    big = await import_file(client, admin, bank, b"x" * (5 * 1024 * 1024 + 1))
    assert big.status_code == 413 and code_of(big) == "IMPORT_FILE_TOO_LARGE"

    odd = "Cột A;Cột B;Cột C\n01/09/2026;120.000;Tiền hàng\n31/02/2026;5.000;ngày sai\n".encode()
    unknown = await import_file(client, admin, bank, odd)
    assert unknown.status_code == 422 and code_of(unknown) == "IMPORT_MAPPING_REQUIRED"
    assert unknown.json()["details"]["preview"][0]["cells"] == ["Cột A", "Cột B", "Cột C"]
    bad = await import_file(client, admin, bank, odd, mapping='{"header_row": 1}')
    assert bad.status_code == 400 and code_of(bad) == "VALIDATION_FAILED"

    mapping = '{"header_row": 1, "date": 0, "amount": 1, "description": 2}'
    ok = await import_file(client, admin, bank, odd, mapping=mapping)
    assert ok.status_code == 200, ok.text
    assert (ok.json()["new_rows"], ok.json()["invalid_rows"]) == (1, [{"row": 3, "reason": "DATE_INVALID"}])
    saved = await client.get(f"{API}/import-mapping", headers=admin, params={"account_id": bank["id"]})
    assert saved.json()["amount"] == 1
    reuse = await import_file(client, admin, bank, odd.replace(b"120.000", b"130.000"))  # saved mapping is used
    assert reuse.status_code == 200 and reuse.json()["new_rows"] == 1

    put = await client.put(f"{API}/import-mapping", headers=admin, json={
        "account_id": bank["id"], "mapping": {"header_row": 2, "date": 0, "credit": 3, "description": 5}})
    assert put.status_code == 200 and put.json()["header_row"] == 2


# ------------------------------------------------------------------ nghiệm thu 10: quyền và cách ly cửa hàng
async def test_only_the_owner_of_the_store_sees_reconciliation(client: AsyncClient):
    shop, _, transfer = await shop_with_invoice(client)
    await imported(client, shop["admin"], shop["bank"], line(1_000, "khong ma"))
    rec = await only_result(client, shop["admin"])

    manager = await create_staff(client, shop["admin"], role="MANAGER")
    for headers in (manager["headers"], shop["staff"]):
        for res in (
            await client.get(API, headers=headers),
            await client.get(f"{API}/dashboard", headers=headers),
            await client.get("/api/v1/bank-transactions", headers=headers),
            await import_file(client, headers, shop["bank"], csv_file(line(1_000, "x"))),
            await resolve(client, headers, rec["id"], "REFUND_CUSTOMER"),
        ):
            assert res.status_code == 403 and code_of(res) == "PERMISSION_DENIED"
    assert (await client.get(API)).status_code == 401

    stranger = await register_admin(client)
    assert (await client.get(f"{API}/{rec['id']}", headers=stranger["headers"])).status_code == 404
    assert (await resolve(client, stranger["headers"], rec["id"], "REFUND_CUSTOMER")).status_code == 404
    assert (await results(client, stranger["headers"])) == []
    theirs = await import_file(client, stranger["headers"], shop["bank"], csv_file(line(1_000, "x")))
    assert theirs.status_code == 404
    steal = await resolve(client, shop["admin"], rec["id"], "MATCH_TO_PAYMENT", payment_id=str(new_uuid7()))
    assert steal.status_code == 404


async def test_old_unauthenticated_routes_are_gone(client: AsyncClient):
    assert (await client.post("/api/v1/webhooks/sepay", json={})).status_code == 404
    assert (await client.get("/api/v1/reconciliation/ledgers")).status_code in (400, 401)  # now a guarded /{id}
    assert (await client.get("/api/v1/reconciliation/exceptions")).status_code in (400, 401)


# ------------------------------------------------------------------ M10-R6: COLLECT_REMAINDER chỉ khi hóa đơn còn chờ
async def test_collect_remainder_is_offered_only_while_the_invoice_waits(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    await imported(client, shop["admin"], shop["bank"], line(259_000, transfer["transfer_code"]))
    rec = await only_result(client, shop["admin"])
    detail = (await client.get(f"{API}/{rec['id']}", headers=shop["admin"])).json()
    assert "COLLECT_REMAINDER" in detail["allowed_actions"]

    await db_execute("UPDATE invoices SET pending_expires_at = now() - interval '1 minute' WHERE id = :i",
                     i=invoice["id"])
    detail = (await client.get(f"{API}/{rec['id']}", headers=shop["admin"])).json()
    assert "COLLECT_REMAINDER" not in detail["allowed_actions"]
    assert "CLASSIFY_NON_REVENUE" in detail["allowed_actions"]  # the money is still unexplained
    res = await resolve(client, shop["admin"], rec["id"], "COLLECT_REMAINDER")
    assert res.status_code == 422 and code_of(res) == "RESOLUTION_NOT_ALLOWED"
    assert "COLLECT_REMAINDER" not in res.json()["details"]["allowed_actions"]
    assert await balance_of(client, shop["admin"], shop["bank"]) == 0


# ------------------------------------------------------------------ nghiệm thu 10 (vế gói): tính năng BANK_RECONCILIATION
async def test_plan_without_bank_reconciliation_is_refused_after_the_permission_check(client: AsyncClient, monkeypatch):
    from app.services import entitlements

    shop = await new_shop(client)
    staff = (await client.get(f"{API}/dashboard", headers=shop["staff"]))
    admin = await client.get(f"{API}/dashboard", headers=shop["admin"])
    assert admin.status_code == 200 and staff.status_code == 403 and code_of(staff) == "PERMISSION_DENIED"

    async def basic_plan(db, store_id):
        return frozenset({"POS"})

    monkeypatch.setattr(entitlements, "plan_features", basic_plan)
    admin = await client.get(f"{API}/dashboard", headers=shop["admin"])
    assert admin.status_code == 403 and code_of(admin) == "ENTITLEMENT_REQUIRED"
    assert admin.json()["details"] == {"feature": "BANK_RECONCILIATION"}
    staff = await client.get(f"{API}/dashboard", headers=shop["staff"])
    assert staff.status_code == 403 and code_of(staff) == "PERMISSION_DENIED"  # the permission check wins


# ------------------------------------------------------------------ kế hoạch M10+M11 6.3: bảng đối chiếu nguồn thu của kỳ
async def test_period_bridge_explains_every_money_in_line(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    await imported(client, shop["admin"], shop["bank"],
                   line(279_000, transfer["transfer_code"]), line(100_000, "ck tien hang"),
                   line(debit=50_000, content="Phi SMS"))
    unmatched = next(r["reconciliation"] for r in await results(client, shop["admin"], result="UNMATCHED"))
    category = await other_income_category(client, shop["admin"])  # no tax group yet
    res = await resolve(client, shop["admin"], unmatched["id"], "RECORD_OTHER_INCOME", category_id=category["id"])
    assert res.status_code == 200, res.text

    now = datetime.now(timezone(timedelta(hours=7)))
    period = f"{now.year}-Q{(now.month - 1) // 3 + 1}"
    bad = await client.get(f"{API}/period-bridge", headers=shop["admin"], params={"period": "2026-Q5"})
    assert bad.status_code in (400, 422)
    res = await client.get(f"{API}/period-bridge", headers=shop["admin"], params={"period": period})
    assert res.status_code == 200, res.text
    bridge = res.json()
    statement = bridge["statement"]
    assert (statement["credit_count"], statement["credit_amount"], statement["debit_amount"]) == (2, 379_000, 50_000)
    assert (statement["applied_to_invoices"], statement["other_income"], statement["unresolved_count"]) == (
        279_000, 100_000, 0)
    assert statement["applied_to_invoices"] + statement["other_income"] == statement["credit_amount"]
    assert (bridge["transfers"]["seen_count"], bridge["transfers"]["seen_amount"]) == (1, 279_000)
    assert bridge["declared_revenue"] == 379_000  # the invoice (cash 100.000 + transfer 279.000)
    assert bridge["unclassified_other_income"] == {"count": 1, "amount": 100_000}  # not declared until classified
    [account] = bridge["accounts"]
    assert account["account_id"] == shop["bank"]["id"] and account["statement"] == statement
    assert account["coverage"]["days_with_lines"] == 1 and account["coverage"]["last_imported_at"]

    patched = await client.patch(f"/api/v1/expense-categories/{category['id']}", headers=shop["admin"],
                                 json={"tax_category_code": "DISTRIBUTION_GOODS"})
    assert patched.status_code == 200, patched.text
    bridge = (await client.get(f"{API}/period-bridge", headers=shop["admin"], params={"period": period})).json()
    assert bridge["declared_revenue"] == 479_000 and bridge["unclassified_other_income"]["count"] == 0

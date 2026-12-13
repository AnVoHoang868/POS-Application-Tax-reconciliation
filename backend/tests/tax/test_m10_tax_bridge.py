"""M10 -> M11: the tax preview lists the bank data to review (BR-TAX-04, BR-REC-09), the revenue book S1a shows
classified other income, and the source digests follow it."""
import uuid
from datetime import datetime, timedelta, timezone

import pytest

from app.modules.tax.collector import collect_source_digests
from tests.helpers import db_execute
from tests.pos.pos_helpers import API as POS, make_product, new_shop
from tests.reconciliation.m10_helpers import imported, line, transfer_invoice, transfer_of
from tests.tax.books_helpers import get_book, rows_of, total_of
from tests.tax.declaration_api_helpers import clock, preview, put_profile, quarter
from tests.tax.source_helpers import vn

__all__ = ["clock"]  # the server clock is DEC_15 2026: Q3 has ended
VN = timezone(timedelta(hours=7))
CATS = "/api/v1/expense-categories"


def _codes(declaration: dict) -> dict:
    return {w["code"]: w for w in declaration["warnings"]}


async def _category(client, shop, **extra) -> dict:
    res = await client.post(CATS, headers=shop["admin"], json={
        "name": f"Thu {uuid.uuid4().hex[:6]}", "type": "OTHER_INCOME", "is_tax_deductible": False, **extra})
    assert res.status_code == 201, res.text
    return res.json()


async def _other_income(client, shop, category: dict, amount: int, when: datetime) -> dict:
    """Other-income slip through the API, then moved back to `when` (M9 refuses a slip older than 30 days)."""
    body = {"id": str(uuid.uuid4()), "category_id": category["id"], "account_id": shop["cash"]["id"],
            "amount": amount}
    res = await client.post("/api/v1/expenses", headers=shop["admin"], json=body)
    assert res.status_code == 201, res.text
    expense = res.json()
    await db_execute("UPDATE expenses SET expense_time = :t WHERE id = :i", t=when, i=expense["id"])
    return expense


@pytest.mark.asyncio
async def test_quarter_preview_lists_the_bank_data_to_review(client):
    shop = await new_shop(client, cash_opening=10_000_000)
    await put_profile(client, shop)
    product = await make_product(client, shop["admin"], price=279_000)
    # a transfer the cashier confirmed by hand in September that no statement ever proved
    invoice = await transfer_invoice(client, shop, product, 279_000)
    transfer = transfer_of(invoice)
    res = await client.post(f"{POS}/invoices/{invoice['id']}/payments/{transfer['id']}/confirm", headers=shop["admin"])
    assert res.status_code == 200, res.text
    await db_execute("UPDATE invoice_payments SET confirmed_at = :t WHERE id = :p", t=vn(9, 10), p=transfer["id"])
    # a money-in line of September nobody explained, and one of October (outside Q3)
    await imported(client, shop["admin"], shop["bank"],
                   line(100_000, "ck tien hang", when=datetime(2026, 9, 12, 9, 0, tzinfo=VN)),
                   line(40_000, "ck khac", when=datetime(2026, 10, 2, 9, 0, tzinfo=VN)))
    # other income with no tax group: not declared, so listed
    await _other_income(client, shop, await _category(client, shop), 5_000_000, vn(9, 15))

    res = await preview(client, shop["admin"], quarter(3))
    assert res.status_code == 200, res.text
    declaration = res.json()
    codes = _codes(declaration)
    assert codes["BANK_LINES_UNRESOLVED"]["params"] == {"count": "1", "amount": "100000"}
    assert codes["MANUAL_PAYMENTS_UNVERIFIED"]["params"] == {"count": "1", "amount": "279000"}
    assert codes["OTHER_INCOME_UNCLASSIFIED"]["params"] == {"count": "1", "amount": "5000000"}
    assert all(codes[c]["severity"] == "WARNING" for c in
               ("BANK_LINES_UNRESOLVED", "MANUAL_PAYMENTS_UNVERIFIED", "OTHER_INCOME_UNCLASSIFIED"))
    assert declaration["blocked"] is False
    assert declaration["revenue_total"] == 0  # warnings never change the figures (the invoice completed in Q4)


@pytest.mark.asyncio
async def test_classified_other_income_is_in_the_revenue_book_and_the_digest(client, db_session):
    shop = await new_shop(client, cash_opening=10_000_000)
    await put_profile(client, shop)
    product = await make_product(client, shop["admin"], price=100_000)
    from tests.tax.source_helpers import sell_at
    await sell_at(client, shop, product, vn(8, 8))
    category = await _category(client, shop, tax_category_code="DISTRIBUTION_GOODS")
    store_id = uuid.UUID(shop["store_id"])
    before = await collect_source_digests(db_session, store_id, 2026, 3, with_expenses=False, with_einvoices=False)
    voucher = await _other_income(client, shop, category, 5_000_000, vn(9, 15))
    after = await collect_source_digests(db_session, store_id, 2026, 3, with_expenses=False, with_einvoices=False)
    assert before["other_income"] != after["other_income"] and before["invoices"] == after["invoices"]

    book = await get_book(client, shop["admin"], "S1A", "2026-07-01", "2026-09-30")
    assert book.status_code == 200, book.text
    descriptions = [r["description"] for r in rows_of(book, "DATA")]
    assert any(voucher["expense_code"] in d and "Thu khác" in d for d in descriptions)
    declared = (await preview(client, shop["admin"], quarter(3))).json()["revenue_total"]
    assert total_of(book) == 5_100_000 == declared

"""S2e-HKD: detail book of money, one block per account (TT152 Dieu 6; m11-forms 4.3).

Source is the account ledger, so closing = opening + in - out is the account balance at the end of the period.
Cash drawers form the "Tien mat" blocks, banks "Tien gui khong ky han", wallets "Vi dien tu". Every DATA row carries
the running balance of its account after that ledger row. The document number is the last 8 characters of the ledger
row id (the ledger has no human code): that column is "assumed". Block totals cover the whole period; only the listed
entries are cut by the limit, so a cut block ends before its closing balance and the closing row still states it.
"""
from __future__ import annotations

from collections import defaultdict

from app.db.enum import AccountTxnType, AccountType
from app.modules.tax.books.codes import BookCode
from app.modules.tax.books.common import SIGNATURE_NOTE, day_text
from app.modules.tax.books.types import (
    COLUMN_ASSUMED, DATA, KIND_MONEY, SECTION, SUBTOTAL, TOTAL, Book, BookContext, Column, Row, row,
)
from app.modules.tax.collector.books_types import CashAccountLine, CashBook, CashEntry

COLUMNS = (
    Column("doc", "Chứng từ: mã giao dịch", "A", source=COLUMN_ASSUMED),
    Column("date", "Chứng từ: ngày, tháng", "B"),
    Column("description", "Diễn giải", "C"),
    Column("in_amount", "Thu / gửi vào", "1", KIND_MONEY),
    Column("out_amount", "Chi / rút ra", "2", KIND_MONEY),
    Column("balance", "Số dư sau giao dịch", "", KIND_MONEY, COLUMN_ASSUMED),
)
TXN_LABELS = {
    AccountTxnType.OPENING: "Số dư đầu", AccountTxnType.ADJUSTMENT: "Điều chỉnh số dư",
    AccountTxnType.TRANSFER_IN: "Chuyển tiền vào", AccountTxnType.TRANSFER_OUT: "Chuyển tiền ra",
    AccountTxnType.PAYMENT_IN: "Thu tiền bán hàng", AccountTxnType.REFUND_OUT: "Hoàn tiền trả hàng",
    AccountTxnType.EXPENSE_OUT: "Chi phí", AccountTxnType.SUPPLIER_PAYMENT_OUT: "Trả nhà cung cấp",
    AccountTxnType.INCOME_IN: "Thu khác", AccountTxnType.IMPORT_PAYMENT: "Thanh toán phiếu nhập",
    AccountTxnType.IMPORT_CANCEL_REFUND: "Hoàn tiền hủy phiếu nhập",
}
GROUP_TITLES = {AccountType.CASH: "Tiền mặt", AccountType.BANK: "Tiền gửi không kỳ hạn",
                AccountType.E_WALLET: "Ví điện tử"}


def _entry_row(entry: CashEntry, balance: int) -> Row:
    label = TXN_LABELS.get(entry.txn_type, entry.txn_type)
    text = f"{label}: {entry.note}" if entry.note else label
    amount = entry.signed_amount
    return row(DATA, doc=str(entry.txn_id)[-8:], date=day_text(entry.moment), description=text,
               in_amount=amount if amount > 0 else None, out_amount=-amount if amount < 0 else None, balance=balance)


def _account_name(account: CashAccountLine) -> str:
    """Banks and wallets are named by the provider when it is known; cash drawers by their own name."""
    if account.account_type == AccountType.CASH:
        return account.name
    return account.bank_name or account.name


def _block(account: CashAccountLine, entries: list[CashEntry]) -> list[Row]:
    title = GROUP_TITLES.get(account.account_type, account.account_type)
    closing = account.opening + account.total_in - account.total_out
    rows = [row(SECTION, description=f"{title}: {_account_name(account)}"),
            row(SUBTOTAL, description="Số dư đầu kỳ", balance=account.opening)]
    balance = account.opening
    for entry in entries:
        balance += entry.signed_amount
        rows.append(_entry_row(entry, balance))
    return rows + [row(SUBTOTAL, description="Tổng thu / gửi vào trong kỳ", in_amount=account.total_in),
                   row(SUBTOTAL, description="Tổng chi / rút ra trong kỳ", out_amount=account.total_out),
                   row(TOTAL, description="Số dư cuối kỳ", balance=closing)]


def build_s2e(ctx: BookContext, data: CashBook) -> Book:
    by_account: dict[object, list[CashEntry]] = defaultdict(list)
    for entry in data.entries:
        by_account[entry.account_id].append(entry)
    rows: list[Row] = []
    for account in data.accounts:
        rows += _block(account, by_account[account.account_id])
    return Book(code=BookCode.S2E, title="Sổ chi tiết tiền (S2e-HKD)", form_ref="S2e-HKD", columns=COLUMNS,
                rows=rows, context=ctx, truncated=data.truncated,
                notes=("Số dư cuối kỳ = số dư đầu kỳ + tổng thu - tổng chi, lấy từ sổ giao dịch tài khoản.",
                       SIGNATURE_NOTE))

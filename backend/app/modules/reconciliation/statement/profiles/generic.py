"""GENERIC profile: no bank signature; the administrator maps columns by header label (spec 6.3, ADR D-02).

It reads the standard fields by common header names, checks the balance chain when a balance column exists and
has no opening / closing / totals rules (ADR 4.2).
"""
from app.modules.reconciliation.statement.profiles.base import (
    AccountNumberRule, AmountMode, BankProfile, Field, HeaderSpec, TxnType,
)

GENERIC = BankProfile(
    code="GENERIC",
    provider="GENERIC",
    signatures=(),
    header=HeaderSpec(
        required=(Field.DATE, Field.CONTENT),
        subheader_tokens=("transaction date", "debit", "credit", "balance", "description", "reference"),
    ),
    columns={
        Field.DATE: ("ngay giao dich", "transaction date", "thoi gian giao dich", "=ngay", "=date"),
        Field.DEBIT: ("phat sinh no", "ghi no", "debit", "so tien ra", "tien ra", "=no", "=chi"),
        Field.CREDIT: ("phat sinh co", "ghi co", "credit", "so tien vao", "tien vao", "=co", "=thu"),
        Field.AMOUNT: ("so tien", "amount", "gia tri giao dich"),
        Field.DIRECTION: ("thu/chi", "loai giao dich", "direction", "dr/cr"),
        Field.BALANCE: ("so du luy ke", "so du cuoi", "so du sau giao dich", "so du", "balance"),
        Field.CONTENT: ("noi dung", "dien giai", "mo ta", "description", "narrative", "details"),
        Field.SOURCE_ID: ("ma giao dich", "so but toan", "so tham chieu", "ma tham chieu", "reference",
                          "transaction id"),
        Field.COUNTERPARTY_NAME: ("ten doi ung", "ten tai khoan doi ung", "ten doi tac", "counterparty name"),
        Field.COUNTERPARTY_ACCOUNT: ("tai khoan doi ung", "so tai khoan doi ung", "counterparty account"),
    },
    amount_mode=AmountMode.DEBIT_CREDIT_COLUMNS,
    date_formats=("dd/MM/yyyy HH:mm:ss", "dd-MM-yyyy HH:mm:ss", "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd HH:mm:ss"),
    thousand_separator=",",
    direction_values={
        "thu": TxnType.CREDIT, "vao": TxnType.CREDIT, "credit": TxnType.CREDIT, "cr": TxnType.CREDIT,
        "in": TxnType.CREDIT, "co": TxnType.CREDIT,
        "chi": TxnType.DEBIT, "ra": TxnType.DEBIT, "debit": TxnType.DEBIT, "dr": TxnType.DEBIT,
        "out": TxnType.DEBIT, "no": TxnType.DEBIT,
    },
    account_number=AccountNumberRule(
        r"(?:tai khoan so|so tai khoan|account no\.?|account number)\s*[:：]?\s*(\d{6,20})"),
)

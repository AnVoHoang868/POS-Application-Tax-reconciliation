"""MB Bank statement profile (SPEC M10 6.3). Layout taken from the spec table, labels are matched by name."""
from app.modules.reconciliation.statement.profiles.base import (
    AccountNumberRule, AmountMode, BankProfile, Field, HeaderSpec, LabelRule, ValuePlace,
)

MB = BankProfile(
    code="MB",
    provider="MB",
    signatures=("ngan hang tmcp quan doi", "account statement"),
    header=HeaderSpec(
        required=(Field.DATE, Field.CONTENT),
        subheader_tokens=("transaction date", "debit", "credit", "balance", "description", "reference"),
    ),
    columns={
        Field.DATE: ("ngay giao dich",),
        Field.DEBIT: ("phat sinh no",),
        Field.CREDIT: ("phat sinh co",),
        Field.BALANCE: ("so du luy ke",),
        Field.CONTENT: ("noi dung", "dien giai"),
        Field.SOURCE_ID: ("so but toan",),
        Field.COUNTERPARTY_NAME: ("ten doi ung", "ten tai khoan doi ung", "ten doi tac"),
        Field.COUNTERPARTY_ACCOUNT: ("tai khoan doi ung", "so tai khoan doi ung", "=tai khoan"),
    },
    amount_mode=AmountMode.DEBIT_CREDIT_COLUMNS,
    date_formats=("dd/MM/yyyy HH:mm:ss",),
    thousand_separator=",",
    account_number=AccountNumberRule(r"account no\.?\s*[:：]?\s*(\d{6,20})"),
    opening_balance=LabelRule(("so du dau ky", "opening balance"), ValuePlace.SAME_CELL_REGEX),
    closing_balance=LabelRule(("so du cuoi ky", "closing balance"), ValuePlace.SAME_CELL_REGEX),
    totals_row=LabelRule(("tong phat sinh", "tong cong", "total"), ValuePlace.COLUMN_OF_SAME_ROW),
    footer_stop=("nguoi lap", "kiem soat", "chu ky"),
)

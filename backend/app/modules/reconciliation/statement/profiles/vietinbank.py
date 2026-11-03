"""VietinBank statement profile (SPEC M10 6.3): date 'dd-MM-yyyy HH:mm:ss', Ghi No / Ghi Co, balance in 'So du cuoi'."""
from app.modules.reconciliation.statement.profiles.base import (
    AccountNumberRule, AmountMode, BankProfile, Field, HeaderSpec, LabelRule, ValuePlace,
)

VIETINBANK = BankProfile(
    code="VIETINBANK",
    provider="VIETINBANK",
    signatures=("ngan hang tmcp cong thuong viet nam", "sao ke chi tiet giao dich"),
    header=HeaderSpec(
        required=(Field.DATE, Field.CONTENT),
        subheader_tokens=("transaction date", "debit", "credit", "balance", "description", "reference"),
    ),
    columns={
        Field.DATE: ("ngay giao dich",),
        Field.DEBIT: ("ghi no",),
        Field.CREDIT: ("ghi co",),
        Field.BALANCE: ("so du cuoi",),
        Field.CONTENT: ("noi dung", "dien giai"),
        Field.SOURCE_ID: ("ma giao dich", "so tham chieu"),
        Field.COUNTERPARTY_NAME: ("ten doi ung", "ten tai khoan doi ung", "ten doi tac"),
        Field.COUNTERPARTY_ACCOUNT: ("tai khoan doi ung", "so tai khoan doi ung", "=tai khoan"),
    },
    amount_mode=AmountMode.DEBIT_CREDIT_COLUMNS,
    date_formats=("dd-MM-yyyy HH:mm:ss",),
    thousand_separator=",",
    account_number=AccountNumberRule(r"tai khoan so\s*[:：]?\s*(\d{6,20})"),
    opening_balance=LabelRule(("so du dau ky", "so du dau"), ValuePlace.COLUMN_OF_SAME_ROW, Field.BALANCE),
    closing_balance=LabelRule(("so du cuoi ky", "so du cuoi"), ValuePlace.COLUMN_OF_SAME_ROW, Field.BALANCE),
    totals_row=LabelRule(("doanh so phat sinh",), ValuePlace.COLUMN_OF_SAME_ROW),
    footer_stop=("nguoi lap", "kiem soat", "chu ky"),
)

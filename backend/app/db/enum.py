from enum import StrEnum


class UserRole(StrEnum):
    ADMIN = "ADMIN"
    MANAGER = "MANAGER"
    STAFF = "STAFF"



class UserStatus(StrEnum):
    ACTIVE = "ACTIVE"
    LOCKED = "LOCKED"


class AccountType(StrEnum):
    CASH = "CASH"
    BANK = "BANK"
    E_WALLET = "E_WALLET"


class AccountStatus(StrEnum):
    ACTIVE = "ACTIVE"
    INACTIVE = "INACTIVE"
    CLOSED = "CLOSED"




class AccountTxnType(StrEnum):
    OPENING = "OPENING"
    ADJUSTMENT = "ADJUSTMENT"
    TRANSFER_IN = "TRANSFER_IN"
    TRANSFER_OUT = "TRANSFER_OUT"
    PAYMENT_IN = "PAYMENT_IN"
    REFUND_OUT = "REFUND_OUT"
    EXPENSE_OUT = "EXPENSE_OUT"
    SUPPLIER_PAYMENT_OUT = "SUPPLIER_PAYMENT_OUT"
    INCOME_IN = "INCOME_IN"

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
    IMPORT_PAYMENT = "IMPORT_PAYMENT"  # M3: trả tiền ngay khi lập phiếu nhập
    IMPORT_CANCEL_REFUND = "IMPORT_CANCEL_REFUND"  # M3: hoàn tiền trả ngay khi hủy phiếu nhập (M3-R6)


class ProductType(StrEnum):
    GOODS = "GOODS"
    SERVICE = "SERVICE"
    COMBO = "COMBO"


class StockMovementType(StrEnum):
    IMPORT_IN = "IMPORT_IN"
    SALE_OUT = "SALE_OUT"
    RETURN_IN = "RETURN_IN"
    ADJUST_IN = "ADJUST_IN"
    ADJUST_OUT = "ADJUST_OUT"
    WRITE_OFF = "WRITE_OFF"
    IMPORT_CANCEL_OUT = "IMPORT_CANCEL_OUT"


class SupplierStatus(StrEnum):
    ACTIVE = "ACTIVE"
    INACTIVE = "INACTIVE"


class ImportReceiptStatus(StrEnum):
    COMPLETED = "COMPLETED"
    CANCELLED = "CANCELLED"


class SupplierDebtStatus(StrEnum):
    UNPAID = "UNPAID"
    PARTIAL = "PARTIAL"
    PAID = "PAID"
    CANCELLED = "CANCELLED"

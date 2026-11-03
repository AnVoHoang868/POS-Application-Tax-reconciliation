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
    SALE_CANCEL_IN = "SALE_CANCEL_IN"  # M5: hoàn tồn khi hủy / hết hạn hóa đơn chờ thanh toán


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


class InvoiceStatus(StrEnum):
    PENDING_PAYMENT = "PENDING_PAYMENT"
    COMPLETED = "COMPLETED"
    CANCELLED = "CANCELLED"


class InvoiceReturnStatus(StrEnum):
    NONE = "NONE"
    PARTIAL = "PARTIAL"
    FULL = "FULL"


class InvoiceLineType(StrEnum):
    NORMAL = "NORMAL"
    COMBO_PARENT = "COMBO_PARENT"  # chỉ để hiển thị, không tính doanh thu / kho
    COMBO_CHILD = "COMBO_CHILD"


class PaymentMethod(StrEnum):
    CASH = "CASH"
    VIETQR = "VIETQR"
    BANK_TRANSFER = "BANK_TRANSFER"
    CARD = "CARD"
    E_WALLET = "E_WALLET"


class PaymentStatus(StrEnum):
    PENDING = "PENDING"
    CONFIRMED = "CONFIRMED"
    CANCELLED = "CANCELLED"
    EXPIRED = "EXPIRED"
    REFUNDED = "REFUNDED"  # khoản đã xác nhận nhưng đã hoàn lại khi hủy hóa đơn chờ


class ConfirmationSource(StrEnum):
    INSTANT = "INSTANT"  # tiền mặt / thẻ / ví: xác nhận ngay tại quầy
    MANUAL = "MANUAL"  # xác nhận thủ công khoản chuyển khoản (BR-POS-08)
    BANK_MATCH = "BANK_MATCH"  # đối soát sao kê ngân hàng (M10); cột varchar(20), không đổi lược đồ


class ProductBusinessStatus(StrEnum):
    ON_SALE = "ON_SALE"
    STOP_SELLING = "STOP_SELLING"


class ReturnStatus(StrEnum):
    PENDING_APPROVAL = "PENDING_APPROVAL"  # M8: vượt ngưỡng hoàn tiền, chưa ghi kho và quỹ (BR-RET-07)
    COMPLETED = "COMPLETED"
    REJECTED = "REJECTED"


class RefundMethod(StrEnum):
    CASH = "CASH"
    BANK_TRANSFER = "BANK_TRANSFER"


class AdjustmentType(StrEnum):
    COUNT = "COUNT"  # đếm định kỳ
    OPENING_BALANCE = "OPENING_BALANCE"  # nhập tồn đầu kỳ


class AdjustmentStatus(StrEnum):
    DRAFT = "DRAFT"
    APPROVED = "APPROVED"
    CANCELLED = "CANCELLED"


class ExpenseType(StrEnum):
    EXPENSE = "EXPENSE"  # M9: phiếu chi
    OTHER_INCOME = "OTHER_INCOME"  # M9: phiếu thu khác


class ExpenseStatus(StrEnum):
    ACTIVE = "ACTIVE"
    VOIDED = "VOIDED"


class ExpenseCategoryStatus(StrEnum):
    ACTIVE = "ACTIVE"
    INACTIVE = "INACTIVE"


class BankTxnType(StrEnum):
    CREDIT = "CREDIT"  # M10: tiền vào
    DEBIT = "DEBIT"  # M10: tiền ra


class BankDataSource(StrEnum):
    STATEMENT_IMPORT = "STATEMENT_IMPORT"  # M10: nhập sao kê
    MANUAL = "MANUAL"  # M10: nhập tay (WEBHOOK thêm khi làm BR-REC-07)


class ReconciliationResult(StrEnum):
    MATCHED = "MATCHED"
    UNDERPAID = "UNDERPAID"
    OVERPAID = "OVERPAID"
    UNMATCHED = "UNMATCHED"
    DUPLICATE = "DUPLICATE"
    MANUAL_CONFIRMED = "MANUAL_CONFIRMED"


class DiscrepancyReason(StrEnum):
    NO_CODE = "NO_CODE"
    AMBIGUOUS_CODE = "AMBIGUOUS_CODE"
    MULTIPLE_CODES = "MULTIPLE_CODES"
    EXPIRED_PAYMENT = "EXPIRED_PAYMENT"
    NOT_PENDING = "NOT_PENDING"
    ACCOUNT_MISMATCH = "ACCOUNT_MISMATCH"
    ALREADY_SETTLED = "ALREADY_SETTLED"


class ReconciliationProcessingStatus(StrEnum):
    UNHANDLED = "UNHANDLED"
    RESOLVED = "RESOLVED"
    IGNORED = "IGNORED"


class ResolutionAction(StrEnum):
    # P-09 (hoãn): OVERPAID V1 chỉ dùng REFUND_CUSTOMER và RECORD_OTHER_INCOME
    MATCH_TO_PAYMENT = "MATCH_TO_PAYMENT"
    REFUND_CUSTOMER = "REFUND_CUSTOMER"
    RECORD_OTHER_INCOME = "RECORD_OTHER_INCOME"
    COLLECT_REMAINDER = "COLLECT_REMAINDER"
    IGNORE = "IGNORE"

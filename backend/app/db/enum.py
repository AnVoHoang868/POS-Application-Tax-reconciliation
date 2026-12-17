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
    BANK_MATCH = "BANK_MATCH"  # M10: matched against an imported bank statement line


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


class DocumentType(StrEnum):
    """M11: chứng từ của phiếu chi. NONE = chưa có chứng từ, không được trừ thuế."""
    HOA_DON = "HOA_DON"
    BANG_KE = "BANG_KE"
    NONE = "NONE"


class PitExpenseGroup(StrEnum):
    """M11: nhóm chi phí [10a]..[10e] của mẫu 02/CNKD-TNCN-QTT. DD là "Đ" mã hóa ASCII."""
    A = "A"
    B = "B"
    C = "C"
    D = "D"
    DD = "DD"
    E = "E"
    NONE = "NONE"


class VatReductionStatus(StrEnum):
    """M11: đánh dấu sản phẩm cho giảm VAT 20% (ND174)."""
    ELIGIBLE = "ELIGIBLE"
    EXCLUDED = "EXCLUDED"
    UNREVIEWED = "UNREVIEWED"


class EinvoiceKind(StrEnum):
    """M11: loại hóa đơn điện tử. Mỗi hóa đơn bán có tối đa một bản ORIGINAL."""
    ORIGINAL = "ORIGINAL"
    ADJUSTMENT = "ADJUSTMENT"
    REPLACEMENT = "REPLACEMENT"
    INFO_ADJUSTMENT = "INFO_ADJUSTMENT"  # buyer-information adjustment: amount 0, no return order


class EinvoiceStatus(StrEnum):
    PENDING = "PENDING"
    ISSUED = "ISSUED"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"


class DeclarationStatus(StrEnum):
    """M11: vòng đời tờ khai. FINALIZED và SUBMITTED khóa số liệu của kỳ."""
    DRAFT = "DRAFT"
    FINALIZED = "FINALIZED"
    SUBMITTED = "SUBMITTED"


class EinvoiceRegistrationStatus(StrEnum):
    """M11: kết quả đăng ký hóa đơn điện tử của cửa hàng; ACCEPTED có `registered_at`."""
    NONE = "NONE"
    PENDING = "PENDING"  # ADR-M11-0002: credentials are valid, the tax authority has not approved the account yet
    ACCEPTED = "ACCEPTED"
    REJECTED = "REJECTED"


class OutboxState(StrEnum):
    """M11: state of an e-invoice outbox row. PENDING, SENDING and POLLING are the live states (one per e-invoice).
    POLLING: the provider accepted the document and its outcome is polled. UNKNOWN: outcome not known, never resent by
    the worker (ADR-M11-0002 3.5)."""
    PENDING = "PENDING"
    SENDING = "SENDING"
    POLLING = "POLLING"
    DONE = "DONE"
    DEAD = "DEAD"
    UNKNOWN = "UNKNOWN"


class OutboxOperation(StrEnum):
    """M11: call made to the e-invoice provider for an outbox row."""
    ISSUE = "ISSUE"
    ADJUST = "ADJUST"
    REPLACE = "REPLACE"
    ERROR_NOTICE = "ERROR_NOTICE"
class BankTxnType(StrEnum):
    CREDIT = "CREDIT"  # money in
    DEBIT = "DEBIT"  # money out: stored only, never matched (BR-REC-04)


class BankDataSource(StrEnum):
    STATEMENT_IMPORT = "STATEMENT_IMPORT"
    MANUAL = "MANUAL"
    WEBHOOK = "WEBHOOK"  # pushed by a payment provider (SePay) in real time (BR-REC-07)


class WebhookProvider(StrEnum):
    SEPAY = "SEPAY"


class ReconciliationResult(StrEnum):
    MATCHED = "MATCHED"
    MANUAL_CONFIRMED = "MANUAL_CONFIRMED"  # payment was confirmed by hand earlier; no second ledger row (BR-REC-09)
    UNDERPAID = "UNDERPAID"
    OVERPAID = "OVERPAID"
    UNMATCHED = "UNMATCHED"


class ProcessingStatus(StrEnum):
    UNHANDLED = "UNHANDLED"
    RESOLVED = "RESOLVED"


class ResolutionAction(StrEnum):
    MATCH_TO_PAYMENT = "MATCH_TO_PAYMENT"
    RECORD_OTHER_INCOME = "RECORD_OTHER_INCOME"
    REFUND_CUSTOMER = "REFUND_CUSTOMER"
    COLLECT_REMAINDER = "COLLECT_REMAINDER"
    CLASSIFY_NON_REVENUE = "CLASSIFY_NON_REVENUE"  # replaces the spec's IGNORE (plan M10+M11, section 5)


class NonRevenueReason(StrEnum):
    OWNER_CAPITAL = "OWNER_CAPITAL"
    LOAN = "LOAN"
    INTERNAL_TRANSFER = "INTERNAL_TRANSFER"
    SUPPLIER_REFUND = "SUPPLIER_REFUND"
    ALREADY_RECORDED = "ALREADY_RECORDED"  # the money is already in the ledger through another document
    OTHER = "OTHER"

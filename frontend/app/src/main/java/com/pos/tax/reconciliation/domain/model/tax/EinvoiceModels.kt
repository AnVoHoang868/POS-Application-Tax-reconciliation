package com.pos.tax.reconciliation.domain.model.tax

import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
import com.pos.tax.reconciliation.core.util.VnDate

/**
 * Trạng thái một hóa đơn điện tử (khác [EinvoiceStatus] là nghĩa vụ đăng ký của cửa hàng). Mã lạ là [UNKNOWN] và
 * màn hình vẫn hiện nguyên mã máy chủ trả (xem [Einvoice.statusCode]).
 */
enum class EinvoiceDocStatus(val code: String) {
    PENDING("PENDING"),
    ISSUED("ISSUED"),
    FAILED("FAILED"),
    CANCELLED("CANCELLED"),
    UNKNOWN("UNKNOWN");

    /** Chỉ hóa đơn chờ hoặc lỗi mới thử lại được; máy chủ vẫn kiểm lại. */
    val canRetry: Boolean get() = this == PENDING || this == FAILED

    companion object {
        fun fromCode(code: String?): EinvoiceDocStatus = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class EinvoiceKind(val code: String) {
    ORIGINAL("ORIGINAL"),
    ADJUSTMENT("ADJUSTMENT"),
    REPLACEMENT("REPLACEMENT"),
    INFO_ADJUSTMENT("INFO_ADJUSTMENT"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): EinvoiceKind = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/**
 * `outbox_state` của hóa đơn: PENDING đang chờ, SENDING đang gửi, POLLING đã gửi và đang chờ SePay trả kết quả,
 * UNKNOWN chưa xác nhận được kết quả, DONE xong, DEAD hết lượt; null là không có lượt gửi nào.
 */
object OutboxState {
    const val PENDING = "PENDING"
    const val SENDING = "SENDING"
    const val POLLING = "POLLING"
    const val UNKNOWN = "UNKNOWN"
    const val DONE = "DONE"
    const val DEAD = "DEAD"
}

/** Mã `error_code` của hóa đơn mà giao diện cần phân biệt. */
object EinvoiceIssueErrorCode {
    const val OUTCOME_UNKNOWN = "OUTCOME_UNKNOWN"
    const val PROVIDER_FAILED = "PROVIDER_FAILED"
}

/** Mã cảnh báo trên một hóa đơn điện tử (`warning`). */
object EinvoiceWarningCode {
    const val EINVOICE_MISSING = "EINVOICE_MISSING"
}

/**
 * Hóa đơn điện tử. Tiền là số nguyên VNĐ (âm với hóa đơn điều chỉnh). Thời điểm giữ chuỗi ISO-8601 UTC của máy chủ,
 * hiển thị mới đổi sang giờ Việt Nam. [kindCode] và [statusCode] giữ mã gốc để hiện khi gặp mã lạ.
 */
data class Einvoice(
    val id: String,
    val invoiceId: String,
    val invoiceCode: String?,
    val kind: EinvoiceKind,
    val kindCode: String,
    val returnOrderId: String?,
    val originalId: String?,
    val status: EinvoiceDocStatus,
    val statusCode: String,
    val amountTotal: Long,
    val vatReductionNoted: Boolean,
    val series: String?,
    val number: Long?,
    val taxAuthorityCode: String?,
    val providerRef: String?,
    val issuedAt: String?,
    val errorCode: String?,
    val errorMessage: String?,
    val firstFailedAt: String?,
    val createdAt: String?,
    val attempt: Int,
    val nextAttemptAt: String?,
    val outboxState: String?,
    val lastError: String?,
    val needsAdjustment: Boolean,
    val warning: String?,
    val providerCode: String = "",
    /** true khi hóa đơn do nhà cung cấp giả lập (MOCK): không có tệp thật. */
    val isSimulated: Boolean = false,
    /** true khi tải được PDF/XML qua máy chủ. */
    val filesAvailable: Boolean = false
) {
    val isOverdueIssue: Boolean get() = warning == EinvoiceWarningCode.EINVOICE_MISSING
    val isSending: Boolean get() = outboxState == OutboxState.SENDING

    private val isOpen: Boolean get() = status == EinvoiceDocStatus.PENDING || status == EinvoiceDocStatus.FAILED

    /** Đã gửi, đang chờ SePay phát hành. `status` vẫn là nguồn sự thật; đây chỉ là chi tiết hiển thị. */
    val isPolling: Boolean get() = status == EinvoiceDocStatus.PENDING && outboxState == OutboxState.POLLING

    /** Chưa xác nhận được kết quả: máy chủ không tự gửi lại và từ chối nút Gửi lại. */
    val isOutcomeUnknown: Boolean
        get() = isOpen && (outboxState == OutboxState.UNKNOWN || errorCode == EinvoiceIssueErrorCode.OUTCOME_UNKNOWN)

    /** SePay đã nhận nhưng báo lỗi. */
    val isProviderFailed: Boolean
        get() = status == EinvoiceDocStatus.FAILED && errorCode == EinvoiceIssueErrorCode.PROVIDER_FAILED
}

/** Một dòng lịch sử gửi; [operation] và [state] là mã máy chủ, mã lạ vẫn hiện nguyên. */
data class EinvoiceOutbox(
    val id: String,
    val operation: String,
    val state: String,
    val attempt: Int,
    val nextAttemptAt: String?,
    val lastError: String?,
    val createdAt: String?
)

/** [buyer] is the buyer block of the document last sent, used to fill the replacement and adjustment forms; null for a retail sale. */
data class EinvoiceDetail(val einvoice: Einvoice, val outbox: List<EinvoiceOutbox>, val buyer: BuyerParams? = null)

data class EinvoicePage(val items: List<Einvoice>, val nextCursor: String?)

/** Bộ lọc danh sách; null là "tất cả". */
data class EinvoiceFilter(val status: EinvoiceDocStatus? = null, val kind: EinvoiceKind? = null) {
    val isActive: Boolean get() = status != null || kind != null
}

enum class RetryAction(val code: String) {
    NONE("NONE"),
    DUE_NOW("DUE_NOW"),
    REQUEUED("REQUEUED"),

    /** Tra cứu thấy SePay đã phát hành: chỉ ghi nhận, không gửi lại. */
    RECOVERED("RECOVERED");

    companion object {
        /** Mã lạ coi như [NONE]: không đổi gì ở giao diện ngoài lời giải thích chung. */
        fun fromCode(code: String?): RetryAction = entries.firstOrNull { it.code == code } ?: NONE
    }
}

enum class RegistrationStatus(val code: String) {
    NONE("NONE"),
    PENDING("PENDING"),
    ACCEPTED("ACCEPTED"),
    REJECTED("REJECTED"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): RegistrationStatus = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** Trạng thái đăng ký hóa đơn điện tử; [overdue] do máy chủ tính, ứng dụng không tự so ngày hạn. */
data class EinvoiceRegistration(
    val providerCode: String,
    val status: RegistrationStatus,
    val registeredAt: String?,
    val message: String?,
    val taxCodePresent: Boolean,
    val obligation: EinvoiceStatus?,
    val deadline: VnDate?,
    val overdue: Boolean,
    /** Phần kết nối SePay; mặc định "chưa kết nối" cho bản MOCK hoặc máy chủ cũ. */
    val setup: SepaySetup = SepaySetup()
)

/** Lý do một hóa đơn bán đang thiếu hóa đơn điện tử. Mã lạ giữ nguyên ở [MissingEinvoice.reasonCode]. */
enum class MissingReason(val code: String) {
    NO_EINVOICE("NO_EINVOICE"),
    PENDING("PENDING"),
    FAILED("FAILED"),
    CANCELLED("CANCELLED"),
    OUTCOME_UNKNOWN("OUTCOME_UNKNOWN"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): MissingReason = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

data class MissingEinvoice(
    val invoiceId: String,
    val invoiceCode: String,
    val completedAt: String?,
    val paymentAmount: Long,
    val einvoiceId: String?,
    val reason: MissingReason,
    val reasonCode: String,
    val errorMessage: String?,
    val attempt: Int
) {
    /** Chỉ hàng đã có bản hóa đơn điện tử mới mở được chi tiết. */
    val canOpen: Boolean get() = einvoiceId != null
}

data class MissingReport(
    val obligation: EinvoiceStatus?,
    val count: Int,
    val truncated: Boolean,
    val items: List<MissingEinvoice>,
    /** Số đơn bán trước ngày đăng ký: không cần hóa đơn điện tử nên không nằm trong danh sách, chỉ được đếm. */
    val beforeRegistration: Int = 0,
    val registeredSince: String? = null
)

/** Mã lỗi riêng của hóa đơn điện tử. */
object EinvoiceErrorCode {
    const val EINVOICE_NOT_REGISTERED = "EINVOICE_NOT_REGISTERED"
    const val EINVOICE_RETRY_NOT_ALLOWED = "EINVOICE_RETRY_NOT_ALLOWED"
    const val EINVOICE_REPLACE_NOT_ALLOWED = "EINVOICE_REPLACE_NOT_ALLOWED"
    const val EINVOICE_ADJUST_NOT_ALLOWED = "EINVOICE_ADJUST_NOT_ALLOWED"
    const val EINVOICE_PROVIDER_UNAVAILABLE = "EINVOICE_PROVIDER_UNAVAILABLE"
    const val EINVOICE_OUTCOME_UNKNOWN = "EINVOICE_OUTCOME_UNKNOWN"
    const val EINVOICE_FILE_UNAVAILABLE = "EINVOICE_FILE_UNAVAILABLE"
    const val EINVOICE_CREDENTIALS_INVALID = "EINVOICE_CREDENTIALS_INVALID"
    const val EINVOICE_PROVIDER_ACCOUNT_TAKEN = "EINVOICE_PROVIDER_ACCOUNT_TAKEN"
    const val EINVOICE_CREDENTIALS_REQUIRED = "EINVOICE_CREDENTIALS_REQUIRED"
    const val EINVOICE_PROVIDER_NOT_SEPAY = "EINVOICE_PROVIDER_NOT_SEPAY"
    const val EINVOICE_HTTPS_REQUIRED = "EINVOICE_HTTPS_REQUIRED"
    const val TAX_CODE_REQUIRED = "TAX_CODE_REQUIRED"
    const val TAX_CODE_TAKEN = "TAX_CODE_TAKEN"
    const val NOT_FOUND = "NOT_FOUND"
}

/** Quy tắc khoảng ngày của màn hóa đơn thiếu: tối đa 366 ngày (khớp máy chủ), không ngày tương lai, năm tối thiểu 2000. */
object EinvoiceMissingRules {
    const val MAX_DAYS = 366L
    const val MIN_YEAR = 2000

    fun isTooLong(from: VnDate, to: VnDate): Boolean = to.epochDay - from.epochDay > MAX_DAYS

    /** Khoảng hợp lệ: ngày kết thúc không trước ngày bắt đầu và không quá [MAX_DAYS]. */
    fun isValid(from: VnDate, to: VnDate): Boolean = to >= from && !isTooLong(from, to)
}

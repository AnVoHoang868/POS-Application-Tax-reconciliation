package com.pos.tax.reconciliation.domain.model.tax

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
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): EinvoiceKind = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** `outbox_state` của hóa đơn: PENDING đang chờ, SENDING đang gửi, null là không có lượt gửi nào đang chạy. */
object OutboxState {
    const val PENDING = "PENDING"
    const val SENDING = "SENDING"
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
    val warning: String?
) {
    val isOverdueIssue: Boolean get() = warning == EinvoiceWarningCode.EINVOICE_MISSING
    val isSending: Boolean get() = outboxState == OutboxState.SENDING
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

data class EinvoiceDetail(val einvoice: Einvoice, val outbox: List<EinvoiceOutbox>)

data class EinvoicePage(val items: List<Einvoice>, val nextCursor: String?)

/** Bộ lọc danh sách; null là "tất cả". */
data class EinvoiceFilter(val status: EinvoiceDocStatus? = null, val kind: EinvoiceKind? = null) {
    val isActive: Boolean get() = status != null || kind != null
}

enum class RetryAction(val code: String) {
    NONE("NONE"),
    DUE_NOW("DUE_NOW"),
    REQUEUED("REQUEUED");

    companion object {
        /** Mã lạ coi như [NONE]: không đổi gì ở giao diện ngoài lời giải thích chung. */
        fun fromCode(code: String?): RetryAction = entries.firstOrNull { it.code == code } ?: NONE
    }
}

enum class RegistrationStatus(val code: String) {
    NONE("NONE"),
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
    val overdue: Boolean
)

/** Lý do một hóa đơn bán đang thiếu hóa đơn điện tử. Mã lạ giữ nguyên ở [MissingEinvoice.reasonCode]. */
enum class MissingReason(val code: String) {
    NO_EINVOICE("NO_EINVOICE"),
    PENDING("PENDING"),
    FAILED("FAILED"),
    CANCELLED("CANCELLED"),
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
    val items: List<MissingEinvoice>
)

/** Mã lỗi riêng của hóa đơn điện tử. */
object EinvoiceErrorCode {
    const val EINVOICE_NOT_REGISTERED = "EINVOICE_NOT_REGISTERED"
    const val EINVOICE_RETRY_NOT_ALLOWED = "EINVOICE_RETRY_NOT_ALLOWED"
    const val EINVOICE_PROVIDER_UNAVAILABLE = "EINVOICE_PROVIDER_UNAVAILABLE"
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

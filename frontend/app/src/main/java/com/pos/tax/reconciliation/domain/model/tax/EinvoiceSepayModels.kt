package com.pos.tax.reconciliation.domain.model.tax

/** `setup_status` của việc kết nối SePay. Mã lạ là [UNKNOWN] và màn hình hiện như chưa kết nối được. */
enum class SetupStatus(val code: String) {
    NOT_CONNECTED("NOT_CONNECTED"),
    WAITING_TAX_APPROVAL("WAITING_TAX_APPROVAL"),
    NEEDS_SELECTION("NEEDS_SELECTION"),
    READY("READY"),
    SUSPENDED("SUSPENDED"),
    REJECTED("REJECTED"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): SetupStatus = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** Lý do tạm ngừng (`suspended_reason`). Mã lạ là [UNKNOWN]. */
enum class SuspendedReason(val code: String) {
    QUOTA_EXHAUSTED("QUOTA_EXHAUSTED"),
    BILLING_UNPAID("BILLING_UNPAID"),
    REGISTRATION_INCOMPLETE("REGISTRATION_INCOMPLETE"),
    NOT_TAX_APPROVED("NOT_TAX_APPROVED"),
    INVALID_CREDENTIALS("INVALID_CREDENTIALS"),
    SERIES_EXPIRED("SERIES_EXPIRED"),
    ACCOUNT_NOT_FOUND("ACCOUNT_NOT_FOUND"),
    TAX_CODE_MISMATCH("TAX_CODE_MISMATCH"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): SuspendedReason = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

data class ProviderTemplate(val templateCode: String, val invoiceSeries: String, val invoiceLabel: String) {
    /** Khóa chọn một cặp mẫu và ký hiệu trong giao diện. */
    val key: String get() = "$templateCode|$invoiceSeries"
}

data class ProviderAccount(
    val id: String,
    val provider: String,
    val active: Boolean,
    val approvedDate: String?,
    val templates: List<ProviderTemplate>
)

/**
 * Trạng thái kết nối SePay của cửa hàng. Không bao giờ chứa khóa bí mật: máy chủ chỉ trả [clientIdMasked].
 * [accounts] chỉ có khi vừa nhập khóa và cần chọn.
 */
data class SepaySetup(
    val status: SetupStatus = SetupStatus.NOT_CONNECTED,
    val suspendedReason: SuspendedReason? = null,
    val suspendedAt: String? = null,
    val credentialsSaved: Boolean = false,
    val clientIdMasked: String? = null,
    val providerAccountId: String? = null,
    val templateCode: String? = null,
    val invoiceSeries: String? = null,
    val sellerStoreXid: String? = null,
    val setupUrl: String? = null,
    val accounts: List<ProviderAccount> = emptyList()
)

data class ProviderAccounts(val accounts: List<ProviderAccount>, val quotaRemaining: Int?)

/** Lựa chọn tài khoản, mẫu và ký hiệu gửi lên khi `NEEDS_SELECTION`. */
data class AccountSelection(
    val accountId: String,
    val templateCode: String,
    val invoiceSeries: String,
    val sellerStoreXid: String? = null
)

/** Hạn ngạch hóa đơn còn lại tại SePay. */
data class EinvoiceUsage(val quotaRemaining: Int, val checkedAt: String?)

enum class EinvoiceFileKind(val code: String, val mime: String, val extension: String) {
    PDF("pdf", "application/pdf", "pdf"),
    XML("xml", "application/xml", "xml")
}

/** Tệp PDF/XML tải về qua máy chủ. */
class EinvoiceFile(val kind: EinvoiceFileKind, val fileName: String?, val bytes: ByteArray)

/** Lý do một dòng đối chiếu lệch. Mã lạ là [UNKNOWN] và giữ nguyên mã ở [MismatchItem.reasonCode]. */
enum class MismatchReason(val code: String) {
    NOT_ISSUED("NOT_ISSUED"),
    ADJUSTMENT_NOT_ISSUED("ADJUSTMENT_NOT_ISSUED"),
    PROVIDER_ONLY("PROVIDER_ONLY"),
    AMOUNT_MISMATCH("AMOUNT_MISMATCH"),
    LATE_ISSUED("LATE_ISSUED"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): MismatchReason = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

data class MismatchItem(
    val reason: MismatchReason,
    val reasonCode: String,
    val invoiceId: String?,
    val invoiceCode: String?,
    val providerRef: String?,
    val posAmount: Long?,
    val providerAmount: Long?,
    /** Hóa đơn điện tử của PosTax đứng sau dòng lệch (chỉ có với lệch số tiền và lập trễ); mở được chi tiết. */
    val einvoiceId: String? = null
)

/**
 * Đối chiếu doanh thu POS với hóa đơn điện tử đã phát hành trong quý. [einvoiceTotal] và [difference] là null khi
 * danh sách bị cắt ([truncated]) vì khi đó tổng chưa biết; không được tự tính thay.
 */
data class ReconciliationReport(
    val taxYear: Int,
    val quarter: Int,
    val posRevenue: Long,
    val einvoiceTotal: Long?,
    val difference: Long?,
    val truncated: Boolean,
    val itemCount: Int,
    val items: List<MismatchItem>,
    /** Có giá trị khi một phần quý nằm trước ngày đăng ký: phần đó không được đưa vào so sánh. */
    val registeredSince: String? = null
)

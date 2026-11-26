package com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDetail
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.RetryError

/** Lý do duy nhất khiến nút "Thử lại gửi" mờ, theo thứ tự ưu tiên: gói hết hạn, mất mạng, chưa xác nhận kết quả, đang gửi. */
enum class RetryWhy { ReadOnly, Offline, OutcomeUnknown, Sending }

/** M11-E2: chi tiết một hóa đơn điện tử và thử lại gửi (không hộp xác nhận: không xóa, không hủy). */
data class TaxEinvoiceUiState(
    val einvoiceId: String = "",
    val nowMillis: Long = 0,
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val detail: EinvoiceDetail? = null,
    val isLoading: Boolean = true,
    val loadError: TaxLoadError? = null,
    /** 404: hóa đơn không tồn tại (khối riêng, không có "Thử lại"). */
    val notFound: Boolean = false,
    val isRetrying: Boolean = false,
    /** Lỗi hiện trong thẻ "Thử lại gửi" (422 EINVOICE_NOT_REGISTERED). */
    val retryError: RetryError? = null,
    /** Lần thử vừa rồi trả `NONE`: hiện giải thích và khóa nút 3 giây. */
    val retryNone: Boolean = false,
    val retryCooldown: Boolean = false,
    /** Lịch sử gửi mở hết; mặc định chỉ ba dòng cuối. */
    val historyExpanded: Boolean = false,
    /** Loại tệp đang tải (PDF hoặc XML); null là không tải gì. */
    val downloadingKind: EinvoiceFileKind? = null
) {
    val canView: Boolean get() = access.canView
    val canManage: Boolean get() = access.canManage
    val isReadOnly: Boolean get() = access.isReadOnly
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    private val status get() = detail?.einvoice?.status

    /** Thanh nút đáy chỉ dựng với người có tax.manage và hóa đơn chờ hoặc lỗi. */
    val showRetryBar: Boolean get() = canManage && !noPermission && status?.canRetry == true

    /** Lý do nút mờ; null = bấm được (nút còn mờ khi đang gửi yêu cầu hoặc đang khóa 3 giây sau `NONE`). */
    val retryWhy: RetryWhy?
        get() = when {
            isReadOnly -> RetryWhy.ReadOnly
            !isOnline -> RetryWhy.Offline
            detail?.einvoice?.isOutcomeUnknown == true -> RetryWhy.OutcomeUnknown
            detail?.einvoice?.isSending == true -> RetryWhy.Sending
            else -> null
        }

    val retryEnabled: Boolean get() = showRetryBar && retryWhy == null && !isRetrying && !retryCooldown

    /** Nút tải PDF/XML chỉ hiện khi máy chủ báo tải được; mờ khi mất mạng hoặc đang tải. */
    val showFiles: Boolean get() = canView && !noPermission && detail?.einvoice?.filesAvailable == true

    val downloadEnabled: Boolean get() = showFiles && isOnline && downloadingKind == null

    /** Dòng lịch sử đang hiển thị: ba dòng cuối khi chưa mở hết. */
    fun visibleOutbox() = detail?.outbox.orEmpty().let { if (historyExpanded || it.size <= HISTORY_PREVIEW) it else it.takeLast(HISTORY_PREVIEW) }

    val hasHiddenHistory: Boolean get() = (detail?.outbox?.size ?: 0) > HISTORY_PREVIEW && !historyExpanded
}

const val HISTORY_PREVIEW = 3

sealed interface TaxEinvoiceUiEvent {
    data object OnRetryLoad : TaxEinvoiceUiEvent
    data object OnRetrySend : TaxEinvoiceUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxEinvoiceUiEvent
    data object OnToggleHistory : TaxEinvoiceUiEvent
    data class OnDownloadFile(val kind: EinvoiceFileKind) : TaxEinvoiceUiEvent
    data object OnOpenOriginal : TaxEinvoiceUiEvent
    data object OnOpenInvoice : TaxEinvoiceUiEvent
    data object OnOpenReturn : TaxEinvoiceUiEvent
    data class OnCopy(val text: String) : TaxEinvoiceUiEvent
    data object OnBack : TaxEinvoiceUiEvent
}

sealed interface TaxEinvoiceUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : TaxEinvoiceUiEffect
    /** Chép vào bảng nhớ tạm; màn hình tự báo "Đã sao chép" (mã không được ghi log). */
    data class CopyText(val text: String) : TaxEinvoiceUiEffect
    /** Mở bảng chia sẻ cho tệp PDF/XML đã ghi vào bộ nhớ tạm (FileProvider). */
    data class ShareFile(val file: SharedTaxFile) : TaxEinvoiceUiEffect
    data class NavigateToEinvoice(val id: String) : TaxEinvoiceUiEffect
    data class NavigateToInvoice(val invoiceId: String) : TaxEinvoiceUiEffect
    data class NavigateToReturn(val returnId: String) : TaxEinvoiceUiEffect
    data object NavigateBack : TaxEinvoiceUiEffect
}

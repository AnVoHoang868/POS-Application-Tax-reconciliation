package com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
import com.pos.tax.reconciliation.domain.model.pos.BuyerRules
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDetail
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.ReplaceError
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
    val downloadingKind: EinvoiceFileKind? = null,
    /** Bảng nhập người mua để lập hóa đơn thay thế. [replaceId] giữ nguyên tới khi thành công để gửi lại không tạo bản thứ hai. */
    val replaceOpen: Boolean = false,
    val replaceId: String = "",
    val buyerTaxCode: String = "",
    val buyerName: String = "",
    val buyerAddress: String = "",
    val buyerEmail: String = "",
    /** "company" or "personal"; the form shows other fields for each. */
    val buyerType: String = "company",
    val buyerContactName: String = "",
    val buyerPhone: String = "",
    val isReplacing: Boolean = false,
    val replaceError: ReplaceError? = null,
    /** Bảng điều chỉnh thông tin dùng chung bốn ô người mua với bảng thay thế. [adjustId] giữ nguyên tới khi thành công. */
    val adjustOpen: Boolean = false,
    val adjustId: String = "",
    val adjustNote: String = "",
    val isAdjusting: Boolean = false,
    val adjustError: ReplaceError? = null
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

    /** Thẻ "Hóa đơn thay thế" chỉ dựng với người có tax.manage và hóa đơn bán đã phát hành (không phải hóa đơn điều chỉnh). */
    val showReplace: Boolean
        get() = canManage && !noPermission && status == EinvoiceDocStatus.ISSUED &&
            (detail?.einvoice?.kind == EinvoiceKind.ORIGINAL || detail?.einvoice?.kind == EinvoiceKind.REPLACEMENT)

    val canOpenReplace: Boolean get() = showReplace && !isReadOnly && isOnline

    /** Thẻ "Điều chỉnh thông tin" chỉ dựng với người có tax.manage và hóa đơn bán gốc đã phát hành (SePay không điều chỉnh hóa đơn thay thế). */
    val showAdjustInfo: Boolean
        get() = canManage && !noPermission && status == EinvoiceDocStatus.ISSUED && detail?.einvoice?.kind == EinvoiceKind.ORIGINAL

    val canOpenAdjust: Boolean get() = showAdjustInfo && !isReadOnly && isOnline

    val buyerIsCompany: Boolean get() = buyerType == BUYER_COMPANY

    val buyerBlank: Boolean
        get() = buyerTaxCode.isBlank() && buyerName.isBlank() && buyerAddress.isBlank() && buyerEmail.isBlank() &&
            buyerContactName.isBlank() && buyerPhone.isBlank()
    val buyerTaxCodeInvalid: Boolean get() = buyerTaxCode.isNotBlank() && BuyerRules.normalizeTaxCode(buyerTaxCode) == null
    val buyerEmailInvalid: Boolean get() = !BuyerRules.isValidEmail(buyerEmail)
    val buyerPhoneInvalid: Boolean get() = !BuyerRules.isValidPhone(buyerPhone)

    /** Có nhập một phần người mua nhưng thiếu ô bắt buộc: công ty cần mã số thuế hợp lệ và tên công ty, cá nhân cần tên người mua. */
    val buyerIncomplete: Boolean
        get() = !buyerBlank && buyerName.isBlank() ||
            !buyerBlank && buyerIsCompany && BuyerRules.normalizeTaxCode(buyerTaxCode) == null

    private val buyerValid: Boolean get() = !buyerIncomplete && !buyerTaxCodeInvalid && !buyerEmailInvalid && !buyerPhoneInvalid

    val replaceEnabled: Boolean get() = canOpenReplace && !isReplacing && buyerValid

    /** Điều chỉnh thông tin cần người mua đúng đầy đủ (khác thay thế, không có chuyện giữ người mua cũ) và một dòng nội dung. */
    val adjustEnabled: Boolean
        get() = canOpenAdjust && !isAdjusting && !buyerBlank && buyerValid && adjustNote.isNotBlank()

    /** Người mua mới; null (cả bốn ô trống) là giữ người mua của đơn bán. */
    fun replaceBuyer(): BuyerParams? = if (buyerBlank) null else BuyerParams(
        type = buyerType, name = buyerName.trim(), taxCode = buyerTaxCode.trim().takeIf { it.isNotEmpty() },
        address = buyerAddress.trim().takeIf { it.isNotEmpty() }, email = buyerEmail.trim().takeIf { it.isNotEmpty() },
        contactName = buyerContactName.trim().takeIf { buyerIsCompany && it.isNotEmpty() },
        phone = buyerPhone.trim().takeIf { it.isNotEmpty() }
    )

    /** Nút tải PDF/XML chỉ hiện khi máy chủ báo tải được; mờ khi mất mạng hoặc đang tải. */
    val showFiles: Boolean get() = canView && !noPermission && detail?.einvoice?.filesAvailable == true

    val downloadEnabled: Boolean get() = showFiles && isOnline && downloadingKind == null

    /** Dòng lịch sử đang hiển thị: ba dòng cuối khi chưa mở hết. */
    fun visibleOutbox() = detail?.outbox.orEmpty().let { if (historyExpanded || it.size <= HISTORY_PREVIEW) it else it.takeLast(HISTORY_PREVIEW) }

    val hasHiddenHistory: Boolean get() = (detail?.outbox?.size ?: 0) > HISTORY_PREVIEW && !historyExpanded
}

const val HISTORY_PREVIEW = 3

const val BUYER_COMPANY = "company"
const val BUYER_PERSONAL = "personal"

/** Dòng nội dung điền sẵn của hóa đơn điều chỉnh thông tin; là chữ in trên hóa đơn nên không nằm trong tài nguyên giao diện. */
const val DEFAULT_ADJUST_NOTE = "Điều chỉnh thông tin người mua"

sealed interface TaxEinvoiceUiEvent {
    data object OnRetryLoad : TaxEinvoiceUiEvent
    data object OnRetrySend : TaxEinvoiceUiEvent
    data object OnReplaceOpen : TaxEinvoiceUiEvent
    data object OnReplaceDismiss : TaxEinvoiceUiEvent
    data class OnReplaceTaxCodeChanged(val value: String) : TaxEinvoiceUiEvent
    data class OnReplaceNameChanged(val value: String) : TaxEinvoiceUiEvent
    data class OnReplaceAddressChanged(val value: String) : TaxEinvoiceUiEvent
    data class OnReplaceEmailChanged(val value: String) : TaxEinvoiceUiEvent
    data class OnReplaceTypeChanged(val value: String) : TaxEinvoiceUiEvent
    data class OnReplaceContactNameChanged(val value: String) : TaxEinvoiceUiEvent
    data class OnReplacePhoneChanged(val value: String) : TaxEinvoiceUiEvent
    data object OnReplaceConfirm : TaxEinvoiceUiEvent
    data object OnAdjustOpen : TaxEinvoiceUiEvent
    data object OnAdjustDismiss : TaxEinvoiceUiEvent
    data class OnAdjustNoteChanged(val value: String) : TaxEinvoiceUiEvent
    data object OnAdjustConfirm : TaxEinvoiceUiEvent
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

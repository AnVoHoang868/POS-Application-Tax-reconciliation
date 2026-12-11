package com.pos.tax.reconciliation.ui.feature.tax.einvoice

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceErrorCode
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceOutbox
import com.pos.tax.reconciliation.domain.model.tax.MismatchReason
import com.pos.tax.reconciliation.domain.model.tax.OutboxState
import com.pos.tax.reconciliation.domain.model.tax.SepaySetup
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.domain.model.tax.SuspendedReason
import com.pos.tax.reconciliation.domain.model.tax.TaxErrorCode
import com.pos.tax.reconciliation.ui.common.ChipTone

/** Giai đoạn chi tiết của hóa đơn qua SePay. Chỉ để hiển thị: `status` mới là nguồn sự thật. */
enum class EinvoiceStage { Polling, OutcomeUnknown, ProviderFailed }

/** Giai đoạn cần nhãn riêng; null khi chỉ cần nhãn trạng thái thường. */
fun einvoiceStageOf(e: Einvoice): EinvoiceStage? = when {
    e.isOutcomeUnknown -> EinvoiceStage.OutcomeUnknown
    e.isPolling -> EinvoiceStage.Polling
    e.isProviderFailed -> EinvoiceStage.ProviderFailed
    else -> null
}

@StringRes
fun EinvoiceStage.labelRes(): Int = when (this) {
    EinvoiceStage.Polling -> R.string.m11_einv_stage_polling
    EinvoiceStage.OutcomeUnknown -> R.string.m11_einv_stage_unknown
    EinvoiceStage.ProviderFailed -> R.string.m11_einv_stage_provider_failed
}

fun EinvoiceStage.tone(): ChipTone = when (this) {
    EinvoiceStage.Polling -> ChipTone.Info
    EinvoiceStage.OutcomeUnknown -> ChipTone.Warning
    EinvoiceStage.ProviderFailed -> ChipTone.Error
}

/** Nhãn trạng thái hàng đợi; mã lạ hoặc null là "không có lượt gửi đang chạy". */
@StringRes
fun outboxStateRes(state: String?): Int = when (state) {
    OutboxState.PENDING -> R.string.m11_einv_outbox_pending
    OutboxState.SENDING -> R.string.m11_einv_outbox_sending
    OutboxState.POLLING -> R.string.m11_einv_outbox_polling
    OutboxState.UNKNOWN -> R.string.m11_einv_outbox_unknown
    OutboxState.DONE -> R.string.m11_einv_outbox_done
    OutboxState.DEAD -> R.string.m11_einv_outbox_dead
    else -> R.string.m11_einv_outbox_none
}

/** Nhãn loại lượt gửi (`operation`); mã lạ là null và màn hình hiện nguyên mã. */
@StringRes
fun outboxOperationRes(operation: String): Int? = when (operation) {
    "ISSUE" -> R.string.m11_einv_op_issue
    "ADJUST" -> R.string.m11_einv_op_adjust
    "REPLACE" -> R.string.m11_einv_op_replace
    "ERROR_NOTICE" -> R.string.m11_einv_op_error_notice
    else -> null
}

/** Nhãn trạng thái một lượt gửi trong lịch sử; mã lạ là null và màn hình hiện nguyên mã. */
@StringRes
fun outboxHistoryStateRes(state: String): Int? = when (state) {
    OutboxState.PENDING, OutboxState.SENDING, OutboxState.POLLING, OutboxState.UNKNOWN, OutboxState.DONE, OutboxState.DEAD ->
        outboxStateRes(state)
    else -> null
}

/** Nhà cung cấp hóa đơn là SePay thật (không phải MOCK hay chưa rõ). */
fun isSepayProvider(providerCode: String?): Boolean = providerCode.equals("SEPAY", ignoreCase = true)

/** Nhãn "Trên SePay" chỉ cho SEPAY; MOCK hoặc chưa rõ dùng nhãn trung tính. */
@StringRes
fun providerAmountLabelRes(providerCode: String?): Int =
    if (isSepayProvider(providerCode)) R.string.m11_recon_provider_amount else R.string.m11_recon_provider_amount_neutral

/** Câu mô tả trạng thái sẵn sàng: chỉ nhắc SePay khi nhà cung cấp là SePay. */
@StringRes
fun SetupStatus.messageRes(providerCode: String?): Int =
    if (this == SetupStatus.READY && !isSepayProvider(providerCode)) R.string.m11_sepay_msg_ready_neutral else messageRes()

/** Các thông báo ở thẻ "Thử lại gửi": mỗi trạng thái chỉ hiện đúng một thông điệp về việc tự gửi lại. */
data class RetryNotices(val autoRetryHint: Boolean, val outcomeUnknown: Boolean, val overdue: Boolean)

/**
 * UNKNOWN: chỉ cảnh báo "không tự gửi lại" (bỏ gợi ý tự thử và cảnh báo quá hạn vì trái nghĩa).
 * Còn lại: gợi ý "tự thử lại theo lịch" chỉ khi còn lượt tự thử; hết lượt thì hàng "Lần thử tiếp theo" ghi "Không có lượt tự thử".
 */
fun retryNoticesOf(e: Einvoice, nowMillis: Long): RetryNotices {
    val unknown = e.isOutcomeUnknown
    return RetryNotices(
        autoRetryHint = !unknown && nextAttemptOf(e, nowMillis) != NextAttempt.None,
        outcomeUnknown = unknown,
        overdue = !unknown && e.isOverdueIssue
    )
}

/** Chip "Quá hạn phát hành" chỉ hiện khi không ở trạng thái UNKNOWN (đã có chip "Chưa xác nhận được kết quả"). */
fun showOverdueChip(e: Einvoice): Boolean = e.isOverdueIssue && !e.isOutcomeUnknown

/** Số lần thử hiển thị: không nhỏ hơn số lượt đã ghi trong lịch sử gửi (máy chủ có thể trả attempt 0). */
fun displayAttemptOf(e: Einvoice, outbox: List<EinvoiceOutbox>): Int = maxOf(e.attempt, outbox.size)

/** Lỗi khi tải PDF/XML, theo mã máy chủ. */
sealed interface FileError {
    /** 409 EINVOICE_FILE_UNAVAILABLE: chưa phát hành hoặc là bản giả lập; tải lại chi tiết để nút biến mất. */
    data object Unavailable : FileError
    data object ProviderUnavailable : FileError
    data object Network : FileError
    /** Máy chủ/nhà cung cấp trả tệp quá chậm (SocketTimeoutException), khác mất mạng. */
    data object Timeout : FileError
    data object PermissionDenied : FileError
    data object Generic : FileError
}

fun AppError.toFileError(): FileError = when {
    this is AppError.Network && isTimeout -> FileError.Timeout
    this is AppError.Network -> FileError.Network
    this is AppError.Api && code == EinvoiceErrorCode.EINVOICE_FILE_UNAVAILABLE -> FileError.Unavailable
    this is AppError.Api && code == EinvoiceErrorCode.EINVOICE_PROVIDER_UNAVAILABLE -> FileError.ProviderUnavailable
    this is AppError.Api && code == TaxErrorCode.PERMISSION_DENIED -> FileError.PermissionDenied
    else -> FileError.Generic
}

@StringRes
fun FileError.messageRes(): Int = when (this) {
    FileError.Unavailable -> R.string.m11_einv_file_err_unavailable
    FileError.ProviderUnavailable -> R.string.m11_einv_err_provider_unavailable
    FileError.Network -> R.string.m11_einv_err_network
    FileError.Timeout -> R.string.m11_einv_err_timeout
    FileError.PermissionDenied -> R.string.m11_permission_denied_snack
    FileError.Generic -> R.string.m11_einv_file_err_generic
}

/** Lỗi khi nhập, xóa khóa hoặc chọn tài khoản SePay; hiện ngay trong màn kết nối. */
sealed interface SetupError {
    data object CredentialsInvalid : SetupError
    data object AccountTaken : SetupError
    data object CredentialsRequired : SetupError
    data object NotSepay : SetupError
    data object TaxCodeRequired : SetupError
    data object HttpsRequired : SetupError
    data object ProviderUnavailable : SetupError
    data object InvalidFormat : SetupError
    data object Network : SetupError
    data object PermissionDenied : SetupError
    data object Generic : SetupError
}

fun AppError.toSetupError(): SetupError = when {
    this is AppError.Network -> SetupError.Network
    this is AppError.Api -> when (code) {
        EinvoiceErrorCode.EINVOICE_CREDENTIALS_INVALID -> SetupError.CredentialsInvalid
        EinvoiceErrorCode.EINVOICE_PROVIDER_ACCOUNT_TAKEN -> SetupError.AccountTaken
        EinvoiceErrorCode.EINVOICE_CREDENTIALS_REQUIRED -> SetupError.CredentialsRequired
        EinvoiceErrorCode.EINVOICE_PROVIDER_NOT_SEPAY -> SetupError.NotSepay
        EinvoiceErrorCode.TAX_CODE_REQUIRED -> SetupError.TaxCodeRequired
        EinvoiceErrorCode.EINVOICE_HTTPS_REQUIRED -> SetupError.HttpsRequired
        EinvoiceErrorCode.EINVOICE_PROVIDER_UNAVAILABLE -> SetupError.ProviderUnavailable
        TaxErrorCode.VALIDATION_FAILED -> SetupError.InvalidFormat
        TaxErrorCode.PERMISSION_DENIED -> SetupError.PermissionDenied
        else -> SetupError.Generic
    }
    else -> SetupError.Generic
}

@StringRes
fun SetupError.messageRes(): Int = when (this) {
    SetupError.CredentialsInvalid -> R.string.m11_sepay_err_credentials_invalid
    SetupError.AccountTaken -> R.string.m11_sepay_err_account_taken
    SetupError.CredentialsRequired -> R.string.m11_sepay_err_credentials_required
    SetupError.NotSepay -> R.string.m11_sepay_err_not_sepay
    SetupError.TaxCodeRequired -> R.string.m11_einv_reg_err_tax_code_required
    SetupError.HttpsRequired -> R.string.m11_sepay_err_https
    SetupError.ProviderUnavailable -> R.string.m11_einv_err_provider_unavailable
    SetupError.InvalidFormat -> R.string.m11_sepay_err_format
    SetupError.Network -> R.string.m11_einv_err_network
    SetupError.PermissionDenied -> R.string.m11_permission_denied_snack
    SetupError.Generic -> R.string.m11_sepay_err_generic
}

fun SetupStatus.tone(): ChipTone = when (this) {
    SetupStatus.READY -> ChipTone.Success
    SetupStatus.WAITING_TAX_APPROVAL, SetupStatus.NEEDS_SELECTION -> ChipTone.Warning
    SetupStatus.SUSPENDED, SetupStatus.REJECTED -> ChipTone.Error
    SetupStatus.NOT_CONNECTED, SetupStatus.UNKNOWN -> ChipTone.Neutral
}

@StringRes
fun SetupStatus.titleRes(): Int = when (this) {
    SetupStatus.NOT_CONNECTED, SetupStatus.UNKNOWN -> R.string.m11_sepay_status_not_connected
    SetupStatus.WAITING_TAX_APPROVAL -> R.string.m11_sepay_status_waiting
    SetupStatus.NEEDS_SELECTION -> R.string.m11_sepay_status_needs_selection
    SetupStatus.READY -> R.string.m11_sepay_status_ready
    SetupStatus.SUSPENDED -> R.string.m11_sepay_status_suspended
    SetupStatus.REJECTED -> R.string.m11_sepay_status_rejected
}

@StringRes
fun SetupStatus.messageRes(): Int = when (this) {
    SetupStatus.NOT_CONNECTED, SetupStatus.UNKNOWN -> R.string.m11_sepay_msg_not_connected
    SetupStatus.WAITING_TAX_APPROVAL -> R.string.m11_sepay_msg_waiting
    SetupStatus.NEEDS_SELECTION -> R.string.m11_sepay_msg_needs_selection
    SetupStatus.READY -> R.string.m11_sepay_msg_ready
    SetupStatus.SUSPENDED -> R.string.m11_sepay_msg_suspended
    SetupStatus.REJECTED -> R.string.m11_sepay_msg_rejected
}

/** Hướng dẫn xử lý theo lý do tạm ngừng; mã lạ hoặc thiếu dùng câu chung. */
@StringRes
fun SuspendedReason?.messageRes(): Int = when (this) {
    SuspendedReason.QUOTA_EXHAUSTED -> R.string.m11_sepay_susp_quota
    SuspendedReason.BILLING_UNPAID -> R.string.m11_sepay_susp_billing_unpaid
    SuspendedReason.REGISTRATION_INCOMPLETE -> R.string.m11_sepay_susp_registration_incomplete
    SuspendedReason.NOT_TAX_APPROVED -> R.string.m11_sepay_susp_not_tax_approved
    SuspendedReason.INVALID_CREDENTIALS -> R.string.m11_sepay_susp_invalid_credentials
    SuspendedReason.SERIES_EXPIRED -> R.string.m11_sepay_susp_series_expired
    SuspendedReason.ACCOUNT_NOT_FOUND -> R.string.m11_sepay_susp_account_not_found
    SuspendedReason.TAX_CODE_MISMATCH -> R.string.m11_sepay_susp_tax_code_mismatch
    SuspendedReason.UNKNOWN, null -> R.string.m11_sepay_susp_unknown
}

/**
 * Có hiện ô nhập khóa không: khi chưa kết nối, bị từ chối, khóa bị thu hồi, hoặc chưa có khóa đã lưu.
 * Các trường hợp còn lại người dùng phải xóa khóa trước rồi mới nhập khóa khác.
 */
fun SepaySetup.allowsCredentialEntry(): Boolean = when (status) {
    SetupStatus.NOT_CONNECTED, SetupStatus.REJECTED, SetupStatus.UNKNOWN -> true
    SetupStatus.SUSPENDED -> suspendedReason == SuspendedReason.INVALID_CREDENTIALS || !credentialsSaved
    else -> !credentialsSaved
}

/** Chỉ mở liên kết https do máy chủ trả; chuỗi khác (http, intent, javascript) bị bỏ. */
fun safeSetupUrl(url: String?): String? = url?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }

@StringRes
fun MismatchReason.labelRes(providerCode: String? = null): Int? = when (this) {
    MismatchReason.NOT_ISSUED -> R.string.m11_recon_reason_not_issued
    MismatchReason.ADJUSTMENT_NOT_ISSUED -> R.string.m11_recon_reason_adjustment
    MismatchReason.PROVIDER_ONLY ->
        if (isSepayProvider(providerCode)) R.string.m11_recon_reason_provider_only else R.string.m11_recon_reason_provider_only_neutral
    MismatchReason.AMOUNT_MISMATCH -> R.string.m11_recon_reason_amount
    MismatchReason.LATE_ISSUED -> R.string.m11_recon_reason_late
    MismatchReason.UNKNOWN -> null
}

fun MismatchReason.tone(): ChipTone = when (this) {
    MismatchReason.LATE_ISSUED -> ChipTone.Info
    MismatchReason.AMOUNT_MISMATCH, MismatchReason.PROVIDER_ONLY -> ChipTone.Error
    MismatchReason.NOT_ISSUED, MismatchReason.ADJUSTMENT_NOT_ISSUED -> ChipTone.Warning
    MismatchReason.UNKNOWN -> ChipTone.Neutral
}

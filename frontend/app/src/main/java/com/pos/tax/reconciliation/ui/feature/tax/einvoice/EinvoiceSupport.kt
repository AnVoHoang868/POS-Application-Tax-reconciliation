package com.pos.tax.reconciliation.ui.feature.tax.einvoice

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceErrorCode
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.OutboxState
import com.pos.tax.reconciliation.domain.model.tax.RegistrationStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxErrorCode
import com.pos.tax.reconciliation.ui.common.ChipTone

/** Tên đối số điều hướng của màn hóa đơn điện tử. */
const val ARG_EINVOICE_STATUS = "status"
const val ARG_EINVOICE_ID = "einvoiceId"

/** Số ký tự tối đa của mã kỹ thuật trước khi rút gọn giữa (mã cơ quan thuế, mã nhà cung cấp). */
const val TECH_CODE_MAX = 24

/** Tông của vạch trái và chip theo trạng thái hóa đơn; trạng thái lạ dùng tông trung tính. */
fun einvoiceTone(status: EinvoiceDocStatus): ChipTone = when (status) {
    EinvoiceDocStatus.PENDING -> ChipTone.Warning
    EinvoiceDocStatus.ISSUED -> ChipTone.Success
    EinvoiceDocStatus.FAILED -> ChipTone.Error
    EinvoiceDocStatus.CANCELLED, EinvoiceDocStatus.UNKNOWN -> ChipTone.Neutral
}

/** Chuỗi nhãn trạng thái; null khi mã lạ (khi đó hiện nguyên mã máy chủ). */
@StringRes
fun einvoiceStatusRes(status: EinvoiceDocStatus): Int? = when (status) {
    EinvoiceDocStatus.PENDING -> R.string.m11_einv_status_pending
    EinvoiceDocStatus.ISSUED -> R.string.m11_einv_status_issued
    EinvoiceDocStatus.FAILED -> R.string.m11_einv_status_failed
    EinvoiceDocStatus.CANCELLED -> R.string.m11_einv_status_cancelled
    EinvoiceDocStatus.UNKNOWN -> null
}

@StringRes
fun einvoiceKindRes(kind: EinvoiceKind): Int? = when (kind) {
    EinvoiceKind.ORIGINAL -> R.string.m11_einv_kind_original
    EinvoiceKind.ADJUSTMENT -> R.string.m11_einv_kind_adjustment
    EinvoiceKind.REPLACEMENT -> R.string.m11_einv_kind_replacement
    EinvoiceKind.INFO_ADJUSTMENT -> R.string.m11_einv_kind_info_adjustment
    EinvoiceKind.UNKNOWN -> null
}

/** Rút gọn giữa nếu dài hơn [max]: "ABCDEFGHIJ…WXYZ". Không đổi chuỗi ngắn. */
fun shortenMiddle(text: String, max: Int = TECH_CODE_MAX): String {
    if (text.length <= max || max < 5) return text
    val keep = max - 1
    val head = (keep + 1) / 2
    val tail = keep - head
    return text.take(head) + "…" + text.takeLast(tail)
}

/**
 * Lần thử tiếp theo của hóa đơn, tính từ dữ liệu máy chủ và giờ hiện tại:
 * thời điểm trong tương lai thì [At]; quá khứ hoặc thiếu thì "đang gửi" hoặc "sắp thử lại" theo `outbox_state`;
 * không có lượt gửi nào đang chạy thì [None].
 */
sealed interface NextAttempt {
    data class At(val iso: String) : NextAttempt
    data object Soon : NextAttempt
    data object Sending : NextAttempt
    data object None : NextAttempt
}

fun nextAttemptOf(e: Einvoice, nowMillis: Long): NextAttempt {
    val state = e.outboxState ?: return NextAttempt.None
    if (state == OutboxState.SENDING) return NextAttempt.Sending
    // Đã xong, hết lượt hoặc chưa xác nhận được kết quả: không có lần thử nào được lên lịch.
    if (state == OutboxState.DONE || state == OutboxState.DEAD || state == OutboxState.UNKNOWN) return NextAttempt.None
    val at = IsoDate.toMillis(e.nextAttemptAt)
    return if (at != null && at > nowMillis) NextAttempt.At(e.nextAttemptAt!!) else NextAttempt.Soon
}

/** Thẻ nghĩa vụ đăng ký, chọn theo dữ liệu máy chủ; ứng dụng không tự so ngày hạn (dùng `overdue`). */
sealed interface RegistrationNotice {
    data class Overdue(val deadline: VnDate?) : RegistrationNotice
    data class Required(val deadline: VnDate?) : RegistrationNotice
    data class Rejected(val message: String?) : RegistrationNotice
    /** Đã đăng ký: chỉ một chip "Đã đăng ký". */
    data object Accepted : RegistrationNotice
    data object None : RegistrationNotice
}

fun registrationNoticeOf(reg: EinvoiceRegistration): RegistrationNotice = when {
    reg.overdue -> RegistrationNotice.Overdue(reg.deadline)
    reg.status == RegistrationStatus.REJECTED -> RegistrationNotice.Rejected(reg.message)
    reg.status == RegistrationStatus.ACCEPTED -> RegistrationNotice.Accepted
    reg.obligation == EinvoiceStatus.REQUIRED_PENDING_REGISTRATION -> RegistrationNotice.Required(reg.deadline)
    else -> RegistrationNotice.None
}

/** Thẻ cảnh báo có thể kèm nút "Đăng ký": chỉ khi thẻ đang cần xử lý (quá hạn, cần đăng ký, bị từ chối). */
fun RegistrationNotice.needsAction(): Boolean =
    this is RegistrationNotice.Overdue || this is RegistrationNotice.Required || this is RegistrationNotice.Rejected

/** Lỗi khi thử lại gửi hóa đơn, theo mã máy chủ (không so chuỗi tiếng Việt). */
sealed interface RetryError {
    /** 422 EINVOICE_NOT_REGISTERED: thẻ cảnh báo trong màn. */
    data object NotRegistered : RetryError
    /** 409 EINVOICE_RETRY_NOT_ALLOWED: toast rồi tải lại chi tiết. */
    data object NotAllowed : RetryError
    data object NotFound : RetryError
    /** 409 EINVOICE_OUTCOME_UNKNOWN: chưa xác nhận được kết quả, không gửi lại để tránh phát hành trùng. */
    data object OutcomeUnknown : RetryError
    /** 503 EINVOICE_PROVIDER_UNAVAILABLE: SePay chưa phản hồi. */
    data object ProviderUnavailable : RetryError
    data object Network : RetryError
    data object PermissionDenied : RetryError
    data object Generic : RetryError
}

fun AppError.toRetryError(): RetryError = when {
    this is AppError.Network -> RetryError.Network
    this is AppError.Api && httpStatus == HTTP_NOT_FOUND -> RetryError.NotFound
    this is AppError.Api && code == EinvoiceErrorCode.EINVOICE_NOT_REGISTERED -> RetryError.NotRegistered
    this is AppError.Api && code == EinvoiceErrorCode.EINVOICE_RETRY_NOT_ALLOWED -> RetryError.NotAllowed
    this is AppError.Api && code == EinvoiceErrorCode.EINVOICE_OUTCOME_UNKNOWN -> RetryError.OutcomeUnknown
    this is AppError.Api && code == EinvoiceErrorCode.EINVOICE_PROVIDER_UNAVAILABLE -> RetryError.ProviderUnavailable
    this is AppError.Api && code == TaxErrorCode.PERMISSION_DENIED -> RetryError.PermissionDenied
    else -> RetryError.Generic
}

/** Lỗi lập hóa đơn thay thế (hiện trong bảng nhập người mua hoặc toast). */
sealed interface ReplaceError {
    data object NotRegistered : ReplaceError
    /** 409 EINVOICE_REPLACE_NOT_ALLOWED: chưa phát hành, đã có bản thay thế, hoặc đơn đã trả hàng. */
    data object NotAllowed : ReplaceError
    data object NotFound : ReplaceError
    /** 409 DUPLICATE_REQUEST: mã đã dùng cho yêu cầu khác (không xảy ra khi bấm lại cùng nội dung). */
    data object Duplicate : ReplaceError
    data object InvalidBuyer : ReplaceError
    data object ProviderUnavailable : ReplaceError
    data object Network : ReplaceError
    data object PermissionDenied : ReplaceError
    data object Generic : ReplaceError
}

fun AppError.toReplaceError(): ReplaceError = when {
    this is AppError.Network -> ReplaceError.Network
    this is AppError.Api && httpStatus == HTTP_NOT_FOUND -> ReplaceError.NotFound
    this is AppError.Api && code == EinvoiceErrorCode.EINVOICE_NOT_REGISTERED -> ReplaceError.NotRegistered
    this is AppError.Api && (code == EinvoiceErrorCode.EINVOICE_REPLACE_NOT_ALLOWED ||
        code == EinvoiceErrorCode.EINVOICE_ADJUST_NOT_ALLOWED) -> ReplaceError.NotAllowed
    this is AppError.Api && code == "DUPLICATE_REQUEST" -> ReplaceError.Duplicate
    this is AppError.Api && code == TaxErrorCode.VALIDATION_FAILED -> ReplaceError.InvalidBuyer
    this is AppError.Api && code == EinvoiceErrorCode.EINVOICE_PROVIDER_UNAVAILABLE -> ReplaceError.ProviderUnavailable
    this is AppError.Api && code == TaxErrorCode.PERMISSION_DENIED -> ReplaceError.PermissionDenied
    else -> ReplaceError.Generic
}

/** Lỗi của điều chỉnh thông tin: cùng loại lỗi với thay thế, chỉ khác câu chữ ở hai trường hợp riêng. */
@StringRes
fun ReplaceError.adjustMessageRes(): Int = when (this) {
    ReplaceError.NotAllowed -> R.string.m11_einv_adjust_err_not_allowed
    ReplaceError.Generic -> R.string.m11_einv_adjust_err_failed
    else -> messageRes()
}

@StringRes
fun ReplaceError.messageRes(): Int = when (this) {
    ReplaceError.NotRegistered -> R.string.m11_einv_err_not_registered
    ReplaceError.NotAllowed -> R.string.m11_einv_replace_err_not_allowed
    ReplaceError.NotFound -> R.string.m11_einv_err_not_found
    ReplaceError.Duplicate -> R.string.m11_einv_replace_err_duplicate
    ReplaceError.InvalidBuyer -> R.string.m11_einv_replace_err_invalid
    ReplaceError.ProviderUnavailable -> R.string.m11_einv_err_provider_unavailable
    ReplaceError.Network -> R.string.m11_einv_err_network
    ReplaceError.PermissionDenied -> R.string.m11_permission_denied_snack
    ReplaceError.Generic -> R.string.m11_einv_replace_err_failed
}

/** Lỗi đăng ký hóa đơn điện tử (hiện trong hộp xác nhận). */
sealed interface RegisterError {
    data object TaxCodeRequired : RegisterError
    data object TaxCodeTaken : RegisterError
    data object ProviderUnavailable : RegisterError
    data object InvalidFormat : RegisterError
    data object Network : RegisterError
    data object PermissionDenied : RegisterError
    data object Generic : RegisterError
}

fun AppError.toRegisterError(): RegisterError = when {
    this is AppError.Network -> RegisterError.Network
    this is AppError.Api -> when (code) {
        EinvoiceErrorCode.TAX_CODE_REQUIRED -> RegisterError.TaxCodeRequired
        EinvoiceErrorCode.TAX_CODE_TAKEN -> RegisterError.TaxCodeTaken
        EinvoiceErrorCode.EINVOICE_PROVIDER_UNAVAILABLE -> RegisterError.ProviderUnavailable
        TaxErrorCode.VALIDATION_FAILED -> RegisterError.InvalidFormat
        TaxErrorCode.PERMISSION_DENIED -> RegisterError.PermissionDenied
        else -> RegisterError.Generic
    }
    else -> RegisterError.Generic
}

@StringRes
fun RegisterError.messageRes(): Int = when (this) {
    RegisterError.TaxCodeRequired -> R.string.m11_einv_reg_err_tax_code_required
    RegisterError.TaxCodeTaken -> R.string.m11_einv_reg_err_tax_code_taken
    RegisterError.ProviderUnavailable -> R.string.m11_einv_reg_err_provider
    RegisterError.InvalidFormat -> R.string.m11_einv_reg_err_format
    RegisterError.Network -> R.string.m11_einv_err_network
    RegisterError.PermissionDenied -> R.string.m11_permission_denied_snack
    RegisterError.Generic -> R.string.m11_einv_reg_err_generic
}

/** Số hóa đơn chưa phát hành từ cảnh báo EINVOICE_MISSING của S1 (`params.count`); null nếu không có dữ liệu. */
fun missingCountOf(warnings: List<com.pos.tax.reconciliation.domain.model.tax.TaxWarning>): Int? =
    warnings.firstOrNull { it.code == WARNING_EINVOICE_MISSING }?.params?.get("count")?.toIntOrNull()

/** Mã cảnh báo của S1 về hóa đơn thiếu và về nghĩa vụ đăng ký. */
const val WARNING_EINVOICE_MISSING = "EINVOICE_MISSING"
const val WARNING_EINVOICE_REGISTRATION_REQUIRED = "EINVOICE_REGISTRATION_REQUIRED"
const val WARNING_EINVOICE_REGISTRATION_OVERDUE = "EINVOICE_REGISTRATION_OVERDUE"

private const val HTTP_NOT_FOUND = 404


package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import com.pos.tax.reconciliation.core.result.AppError

/** Ô của biểu mẫu nhập tay, theo thứ tự tiêu điểm (con trỏ về ô lỗi đầu tiên theo thứ tự này). */
enum class ManualField { AMOUNT, ACCOUNT, TIME, DESCRIPTION, SOURCE_ID, COUNTERPARTY_NAME, COUNTERPARTY_ACCOUNT }

/** Lỗi cấp biểu mẫu (khối lỗi gửi, không gắn với một ô). */
enum class ManualIssue {
    /** Mất mạng, hết giờ hoặc 5xx: chưa rõ giao dịch đã được ghi chưa. Ô bị khóa, chỉ "Thử lại" cùng id. */
    UNKNOWN_OUTCOME,

    /** 409 IMPORT_IN_PROGRESS: tài khoản đang bị nhập tệp, chưa ghi gì. */
    IMPORT_IN_PROGRESS,

    /** 503 OPERATION_TIMEOUT: máy chủ quá tải nên đã hủy (rollback), chưa ghi gì, thử lại cùng id. */
    TIMEOUT,

    /** 409 IMPORT_IN_PROGRESS `LOCK_TIMEOUT`, `DEADLOCK`, `SERIALIZATION_FAILURE`: tranh chấp khóa, chưa ghi, thử lại sau vài giây. */
    LOCK_CONFLICT,

    /** 409 STATE_CONFLICT (`PAYMENT_ALREADY_SETTLED`, `UNIQUE_CONFLICT`, `REFERENCE_CONFLICT`): đã rollback, thử lại cùng id. */
    STATE_CONFLICT,

    /** 429, hoặc mã 409/503 lạ (deadlock...): bận, thử lại sau. */
    BUSY,
    NOT_FOUND,

    /** 409 DUPLICATE_REQUEST: cùng id nhưng khác nội dung. */
    DUPLICATE_ID,

    /** 400 VALIDATION_FAILED có trường lạ hoặc không nêu trường. */
    VALIDATION,
    GENERIC
}

/** Kết quả phân loại một lỗi khi gửi giao dịch nhập tay (thuần Kotlin). */
sealed interface ManualFailure {
    /** Chưa rõ đã ghi chưa: khóa ô, "Thử lại" dùng đúng id và đúng payload. */
    data object UnknownOutcome : ManualFailure

    /** Lỗi theo một ô, thông báo cố định (không dùng `message` hay `details` của máy chủ). */
    data class Field(val field: ManualField, val reason: FieldReason) : ManualFailure

    /** 400 VALIDATION_FAILED: các ô máy chủ nêu tên; [generic] true khi có trường lạ hoặc không nêu trường. */
    data class Validation(val fields: Set<ManualField>, val generic: Boolean) : ManualFailure

    /** Lỗi cấp biểu mẫu. [retryable] true: nút "Thử lại" gửi lại cùng id (chắc chắn chưa ghi). */
    data class Form(val issue: ManualIssue, val retryable: Boolean) : ManualFailure
    data object PermissionDenied : ManualFailure
    data object ReadOnly : ManualFailure
    data object EntitlementRequired : ManualFailure
}

enum class FieldReason { ACCOUNT_NOT_BANK, SOURCE_ID_EXISTS, INVALID }

/**
 * Ánh xạ [AppError] của POST /bank-transactions sang [ManualFailure] theo `error.code` và `details.reason` (m10-spec 7.2).
 * Không so chuỗi thông báo. Mã lạ được chịu bằng thông báo chung kèm "Thử lại" (vòng C có thể thêm mã 409/503/429).
 */
object ManualErrorMapper {
    private val fieldNames = mapOf(
        "amount" to ManualField.AMOUNT,
        "account_id" to ManualField.ACCOUNT,
        "transaction_time" to ManualField.TIME,
        "description" to ManualField.DESCRIPTION,
        "source_transaction_id" to ManualField.SOURCE_ID,
        "counterparty_name" to ManualField.COUNTERPARTY_NAME,
        "counterparty_account" to ManualField.COUNTERPARTY_ACCOUNT
    )

    fun map(error: AppError): ManualFailure = when (error) {
        is AppError.Network, is AppError.Unknown -> ManualFailure.UnknownOutcome
        is AppError.Api -> mapApi(error)
    }

    private fun mapApi(error: AppError.Api): ManualFailure = when (error.code) {
        "ENTITLEMENT_REQUIRED" -> ManualFailure.EntitlementRequired
        "SUBSCRIPTION_READ_ONLY" -> ManualFailure.ReadOnly
        "PERMISSION_DENIED" -> ManualFailure.PermissionDenied
        "NOT_FOUND" -> ManualFailure.Form(ManualIssue.NOT_FOUND, retryable = false)
        "IMPORT_ACCOUNT_NOT_BANK" -> ManualFailure.Field(ManualField.ACCOUNT, FieldReason.ACCOUNT_NOT_BANK)
        "DUPLICATE_REQUEST" ->
            if (error.details?.get("reason") == "SOURCE_ID_EXISTS") ManualFailure.Field(ManualField.SOURCE_ID, FieldReason.SOURCE_ID_EXISTS)
            else ManualFailure.Form(ManualIssue.DUPLICATE_ID, retryable = false)
        // Không reason (khóa tư vấn bận), REMATCH_RUNNING hoặc lạ: tài khoản đang bị nhập tệp. Ba lý do khóa: thử lại sau vài giây.
        "IMPORT_IN_PROGRESS" ->
            if (lockReason(error)) ManualFailure.Form(ManualIssue.LOCK_CONFLICT, retryable = true)
            else ManualFailure.Form(ManualIssue.IMPORT_IN_PROGRESS, retryable = true)
        "STATE_CONFLICT" ->
            if (lockReason(error)) ManualFailure.Form(ManualIssue.LOCK_CONFLICT, retryable = true)
            else ManualFailure.Form(ManualIssue.STATE_CONFLICT, retryable = true)
        "OPERATION_TIMEOUT" -> ManualFailure.Form(ManualIssue.TIMEOUT, retryable = true)
        "VALIDATION_FAILED" -> validation(error.details)
        else -> otherCode(error)
    }

    private fun lockReason(error: AppError.Api): Boolean =
        (error.details?.get("reason") as? String)?.trim()?.uppercase() in setOf("LOCK_TIMEOUT", "DEADLOCK", "SERIALIZATION_FAILURE")

    /** Mã không có trong danh sách: theo HTTP. Không có mã đọc được mà 5xx thì chưa rõ kết quả (giữ khóa). */
    private fun otherCode(error: AppError.Api): ManualFailure = when {
        error.httpStatus == 429 -> ManualFailure.Form(ManualIssue.BUSY, retryable = true)
        error.httpStatus >= 500 && (error.code == "UNKNOWN" || error.code.isBlank()) -> ManualFailure.UnknownOutcome
        error.httpStatus == 409 || error.httpStatus == 503 -> ManualFailure.Form(ManualIssue.BUSY, retryable = true)
        error.httpStatus >= 500 -> ManualFailure.UnknownOutcome
        else -> ManualFailure.Form(ManualIssue.GENERIC, retryable = true)
    }

    /** `details.fields[].field`: lấy phần cuối của tên trường (ví dụ `body.amount` thành `amount`). */
    private fun validation(details: Map<String, Any?>?): ManualFailure {
        val names = (details?.get("fields") as? List<*>)
            ?.mapNotNull { (it as? Map<*, *>)?.get("field") as? String }
            ?.map { it.substringAfterLast('.') }
            .orEmpty()
        val known = names.mapNotNull { fieldNames[it] }.toSet()
        return ManualFailure.Validation(fields = known, generic = names.isEmpty() || names.any { it !in fieldNames })
    }
}

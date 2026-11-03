package com.pos.tax.reconciliation.ui.feature.reconciliation.common

import com.pos.tax.reconciliation.core.result.AppError

/** Loại lỗi của tổng quan, danh sách, chi tiết và xử lý sai lệch M10 (không so chuỗi thông báo của máy chủ). */
enum class ReconIssue {
    NETWORK, GENERIC,

    /** Lỗi 5xx hoặc không rõ khi GHI: chưa biết máy chủ đã xử lý chưa (kiểm bằng GET, không gửi lại). */
    UNKNOWN_OUTCOME,
    ENTITLEMENT_REQUIRED, SUBSCRIPTION_READ_ONLY, PERMISSION_DENIED, NOT_FOUND,
    VALIDATION_NOTE, VALIDATION_PAYMENT, VALIDATION_CATEGORY, VALIDATION_OTHER,
    ALREADY_RESOLVED,

    /** 422 RESOLUTION_NOT_ALLOWED không thuộc các lý do riêng bên dưới. */
    NOT_ALLOWED, AMOUNT_MISMATCH, PAYMENT_ACCOUNT_MISMATCH, INVOICE_NOT_PENDING,
    PAYMENT_NOT_PENDING, CATEGORY_INACTIVE,

    /** 409 STATE_CONFLICT `LOCK_TIMEOUT`, `DEADLOCK`, `SERIALIZATION_FAILURE`: đã rollback, chưa ghi, thử lại được. */
    LOCK_TIMEOUT,

    /** 429 (kể cả 429 của nginx không có details): thao tác quá nhanh. */
    RATE_LIMITED,

    /** 503 OPERATION_TIMEOUT khi GHI: máy chủ bảo đảm đã rollback, chưa ghi gì, thử lại được (không cần kiểm tra lại). */
    TIMEOUT,

    /** 409 STATE_CONFLICT `PAYMENT_ALREADY_SETTLED`, `UNIQUE_CONFLICT`, `REFERENCE_CONFLICT` (hoặc lý do lạ): trạng thái đã đổi. */
    STATE_CHANGED
}

/** [expected] và [actual] chỉ có khi [ReconIssue.AMOUNT_MISMATCH] (số tiền máy chủ trả trong `details`). */
data class ReconFailure(val issue: ReconIssue, val expected: Long? = null, val actual: Long? = null)

/** Ánh xạ [AppError] sang [ReconFailure] theo `error.code` và `details.reason`. Thuần Kotlin. */
object ReconErrorMapper {

    /** [isWrite] true cho lời gọi ghi: lỗi mạng hoặc 5xx khi đó là [ReconIssue.UNKNOWN_OUTCOME]. */
    fun map(error: AppError, isWrite: Boolean = false): ReconFailure = when (error) {
        is AppError.Network -> ReconFailure(if (isWrite) ReconIssue.UNKNOWN_OUTCOME else ReconIssue.NETWORK)
        is AppError.Unknown -> ReconFailure(if (isWrite) ReconIssue.UNKNOWN_OUTCOME else ReconIssue.GENERIC)
        is AppError.Api -> mapApi(error, isWrite)
    }

    private fun mapApi(error: AppError.Api, isWrite: Boolean): ReconFailure {
        val details = error.details
        return when (error.code) {
            "ENTITLEMENT_REQUIRED" -> ReconFailure(ReconIssue.ENTITLEMENT_REQUIRED)
            "SUBSCRIPTION_READ_ONLY" -> ReconFailure(ReconIssue.SUBSCRIPTION_READ_ONLY)
            "PERMISSION_DENIED" -> ReconFailure(ReconIssue.PERMISSION_DENIED)
            "NOT_FOUND" -> ReconFailure(ReconIssue.NOT_FOUND)
            "RECONCILIATION_ALREADY_RESOLVED" -> ReconFailure(ReconIssue.ALREADY_RESOLVED)
            "PAYMENT_NOT_PENDING" -> ReconFailure(ReconIssue.PAYMENT_NOT_PENDING)
            "PAYMENT_ACCOUNT_MISMATCH" -> ReconFailure(ReconIssue.PAYMENT_ACCOUNT_MISMATCH)
            "EXPENSE_CATEGORY_INACTIVE" -> ReconFailure(ReconIssue.CATEGORY_INACTIVE)
            // 409 STATE_CONFLICT: ba lý do khóa thì thử lại được; còn lại (PAYMENT_ALREADY_SETTLED, UNIQUE_CONFLICT,
            // REFERENCE_CONFLICT, lý do lạ hoặc vắng) là trạng thái đã đổi nên làm mới chi tiết.
            "STATE_CONFLICT" -> when ((details?.get("reason") as? String)?.trim()?.uppercase()) {
                "LOCK_TIMEOUT", "DEADLOCK", "SERIALIZATION_FAILURE" -> ReconFailure(ReconIssue.LOCK_TIMEOUT)
                else -> ReconFailure(ReconIssue.STATE_CHANGED)
            }
            // 503: đã rollback, chưa ghi gì. Chỉ lời gọi ghi mới cần câu "chưa ghi gì"; đọc thì là lỗi chung.
            "OPERATION_TIMEOUT" -> ReconFailure(if (isWrite) ReconIssue.TIMEOUT else ReconIssue.GENERIC)
            "RATE_LIMITED" -> ReconFailure(ReconIssue.RATE_LIMITED)
            "RESOLUTION_NOT_ALLOWED" -> when (details?.get("reason") as? String) {
                "AMOUNT_MISMATCH" -> ReconFailure(
                    ReconIssue.AMOUNT_MISMATCH,
                    expected = (details["expected"] as? Number)?.toLong(),
                    actual = (details["actual"] as? Number)?.toLong()
                )
                "PAYMENT_ACCOUNT_MISMATCH" -> ReconFailure(ReconIssue.PAYMENT_ACCOUNT_MISMATCH)
                "INVOICE_NOT_PENDING" -> ReconFailure(ReconIssue.INVOICE_NOT_PENDING)
                else -> ReconFailure(ReconIssue.NOT_ALLOWED)
            }
            "VALIDATION_FAILED" -> validation(details)
            else -> when {
                error.httpStatus == 429 -> ReconFailure(ReconIssue.RATE_LIMITED)
                isWrite && error.httpStatus >= 500 -> ReconFailure(ReconIssue.UNKNOWN_OUTCOME)
                else -> ReconFailure(ReconIssue.GENERIC)
            }
        }
    }

    /** `details.fields[].field`: lấy phần cuối của tên trường (ví dụ `body.note` thành `note`). */
    private fun validation(details: Map<String, Any?>?): ReconFailure {
        val fields = (details?.get("fields") as? List<*>)
            ?.mapNotNull { (it as? Map<*, *>)?.get("field") as? String }
            ?.map { it.substringAfterLast('.') }
            .orEmpty()
        return when {
            "note" in fields -> ReconFailure(ReconIssue.VALIDATION_NOTE)
            "payment_id" in fields -> ReconFailure(ReconIssue.VALIDATION_PAYMENT)
            "category_id" in fields -> ReconFailure(ReconIssue.VALIDATION_CATEGORY)
            else -> ReconFailure(ReconIssue.VALIDATION_OTHER)
        }
    }
}

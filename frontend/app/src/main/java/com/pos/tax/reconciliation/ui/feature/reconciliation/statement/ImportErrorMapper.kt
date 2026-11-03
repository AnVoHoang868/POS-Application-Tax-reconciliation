package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.reconciliation.FileCheckError

/**
 * Ánh xạ lỗi sang [ImportFailure] theo mã HTTP, `error.code` và `details.reason`, không so chuỗi tiếng Việt
 * (AGENT_FRONTEND mục 8, m10-spec 7.2). Thuần Kotlin. Thân không phải JSON (413, 5xx của nginx) đến đây với
 * `code = UNKNOWN` và chỉ còn mã HTTP; mọi mã hoặc reason lạ đều có nhánh an toàn.
 */
object ImportErrorMapper {

    /** Reason của IMPORT_IN_PROGRESS và STATE_CONFLICT là tranh chấp khóa: đã rollback, thử lại sau vài giây. */
    private val lockReasons = setOf("LOCK_TIMEOUT", "DEADLOCK", "SERIALIZATION_FAILURE")

    /** Số dòng tiền hỏng đọc tối đa từ `details.rows` (máy chủ trả tối đa 20). */
    private const val MAX_BAD_ROWS = 20

    fun map(error: AppError): ImportFailure = when (error) {
        is AppError.Network -> ImportFailure(ImportIssue.NETWORK)
        is AppError.Unknown -> ImportFailure(ImportIssue.GENERIC)
        is AppError.Api -> mapApi(error)
    }

    private fun mapApi(error: AppError.Api): ImportFailure {
        // 401 sớm của POST imports (thiếu Bearer) và mọi 401 khác: phiên do ErrorHandler toàn cục xử lý.
        if (error.httpStatus == 401) return ImportFailure(ImportIssue.SESSION_ENDED)
        val reason = (error.details?.get("reason") as? String)?.trim()?.uppercase()
        return when (error.code) {
            "IMPORT_FILE_INVALID" -> fileInvalid(error, reason)
            "IMPORT_FILE_TOO_LARGE" -> ImportFailure(ImportIssue.FILE_TOO_LARGE, reasonCode = reason)
            "IMPORT_MAPPING_REQUIRED" -> ImportFailure(ImportIssue.MAPPING_REQUIRED)
            "VALIDATION_FAILED" -> ImportFailure(ImportIssue.INVALID_MAPPING)
            "IMPORT_ACCOUNT_NOT_BANK" -> ImportFailure(ImportIssue.ACCOUNT_NOT_BANK)
            "IMPORT_ACCOUNT_MISMATCH" -> ImportFailure(ImportIssue.ACCOUNT_MISMATCH)
            "IMPORT_BALANCE_MISMATCH" ->
                ImportFailure(ImportIssue.BALANCE_MISMATCH, row = (error.details?.get("row") as? Number)?.toInt())
            // Không reason (khóa tư vấn bận), REMATCH_RUNNING hoặc lạ: "đang có lần nhập khác". Ba lý do khóa: thử lại sau vài giây.
            "IMPORT_IN_PROGRESS" ->
                ImportFailure(if (reason in lockReasons) ImportIssue.LOCK_CONFLICT else ImportIssue.IN_PROGRESS)
            "STATE_CONFLICT" ->
                ImportFailure(if (reason in lockReasons) ImportIssue.LOCK_CONFLICT else ImportIssue.STATE_CONFLICT)
            "RATE_LIMITED" -> ImportFailure(
                when (reason) {
                    "IMPORT_QUEUE_FULL" -> ImportIssue.QUEUE_FULL
                    "IMPORT_STORE_BUSY" -> ImportIssue.STORE_BUSY
                    else -> ImportIssue.RATE_LIMITED   // 429 của nginx: không có details
                }
            )
            "OPERATION_TIMEOUT" -> ImportFailure(ImportIssue.TIMEOUT)
            "DUPLICATE_REQUEST" -> ImportFailure(ImportIssue.DUPLICATE_REQUEST)
            "ENTITLEMENT_REQUIRED" -> ImportFailure(ImportIssue.ENTITLEMENT_REQUIRED)
            "SUBSCRIPTION_READ_ONLY" -> ImportFailure(ImportIssue.SUBSCRIPTION_READ_ONLY)
            "PERMISSION_DENIED" -> ImportFailure(ImportIssue.PERMISSION_DENIED)
            "NOT_FOUND" -> ImportFailure(ImportIssue.ACCOUNT_UNAVAILABLE)
            // Không có mã đọc được (thân không phải khung API): chỉ dựa mã HTTP.
            else -> when (error.httpStatus) {
                413 -> ImportFailure(ImportIssue.FILE_TOO_LARGE)
                429 -> ImportFailure(ImportIssue.RATE_LIMITED)
                else -> ImportFailure(ImportIssue.GENERIC)
            }
        }
    }

    private fun fileInvalid(error: AppError.Api, reason: String?): ImportFailure {
        if (reason != "ROW_MONEY_UNREADABLE") return ImportFailure(ImportIssue.FILE_INVALID, reasonCode = reason)
        val rows = (error.details?.get("rows") as? List<*>).orEmpty()
            .mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                val row = (map["row"] as? Number)?.toInt() ?: return@mapNotNull null
                ImportBadRow(row, (map["reason"] as? String).orEmpty())
            }
            .take(MAX_BAD_ROWS)
        return ImportFailure(
            ImportIssue.FILE_INVALID,
            reasonCode = reason,
            badRows = rows,
            totalBadRows = (error.details?.get("total_bad_rows") as? Number)?.toInt()
        )
    }

    fun fromFileCheck(error: FileCheckError): ImportIssue = when (error) {
        FileCheckError.TYPE -> ImportIssue.FILE_TYPE
        FileCheckError.SIZE -> ImportIssue.FILE_SIZE
        FileCheckError.EMPTY -> ImportIssue.FILE_EMPTY
        FileCheckError.UNREADABLE -> ImportIssue.FILE_UNREADABLE
    }
}

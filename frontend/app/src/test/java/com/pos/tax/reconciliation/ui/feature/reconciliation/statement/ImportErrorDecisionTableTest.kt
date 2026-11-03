package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bảng quyết định lỗi nhập sao kê theo mã HTTP, `error.code`, `details.reason` và thân không phải JSON (m10-spec 7.2, vòng FE-4). */
class ImportErrorDecisionTableTest {

    private fun api(code: String, status: Int, details: Map<String, Any?>? = null) =
        AppError.Api(httpStatus = status, code = code, message = "không dùng để so sánh", details = details)

    private fun issueOf(code: String, status: Int, reason: String? = null) =
        ImportErrorMapper.map(api(code, status, reason?.let { mapOf("reason" to it) })).issue

    @Test
    fun `429 tach hang cho day, cua hang ban, va 429 cua nginx khong co details`() {
        assertEquals(ImportIssue.QUEUE_FULL, issueOf("RATE_LIMITED", 429, "IMPORT_QUEUE_FULL"))
        assertEquals(ImportIssue.STORE_BUSY, issueOf("RATE_LIMITED", 429, "IMPORT_STORE_BUSY"))
        assertEquals(ImportIssue.RATE_LIMITED, issueOf("RATE_LIMITED", 429))
        assertEquals(ImportIssue.RATE_LIMITED, issueOf("RATE_LIMITED", 429, "MA_LA"))
        // Không có mã đọc được: chỉ còn mã HTTP.
        assertEquals(ImportIssue.RATE_LIMITED, issueOf("UNKNOWN", 429))
        val strings = listOf(ImportIssue.QUEUE_FULL, ImportIssue.STORE_BUSY, ImportIssue.RATE_LIMITED).map { ImportLabels.transientRes(it) }
        assertEquals("ba câu riêng", 3, strings.toSet().size)
        assertEquals(R.string.recon_err_import_queue_full, ImportLabels.transientRes(ImportIssue.QUEUE_FULL))
        assertEquals(R.string.recon_err_import_store_busy, ImportLabels.transientRes(ImportIssue.STORE_BUSY))
        assertEquals(R.string.recon_err_rate_limited, ImportLabels.transientRes(ImportIssue.RATE_LIMITED))
    }

    @Test
    fun `moi nhanh 429 va 503 va tranh chap deu thu lai duoc va co chuoi`() {
        val transient = listOf(
            ImportIssue.RATE_LIMITED, ImportIssue.QUEUE_FULL, ImportIssue.STORE_BUSY, ImportIssue.TIMEOUT,
            ImportIssue.LOCK_CONFLICT, ImportIssue.STATE_CONFLICT, ImportIssue.IN_PROGRESS, ImportIssue.NETWORK, ImportIssue.GENERIC
        )
        transient.forEach { assertTrue("$it", it.isTransient) }
        listOf(ImportIssue.FILE_INVALID, ImportIssue.FILE_TOO_LARGE, ImportIssue.SESSION_ENDED, ImportIssue.ACCOUNT_MISMATCH)
            .forEach { assertFalse("$it", it.isTransient) }
        transient.filter { it != ImportIssue.NETWORK }.forEach {
            assertTrue("$it phải có chuỗi", ImportLabels.transientRes(it) != null)
        }
    }

    @Test
    fun `503 OPERATION_TIMEOUT la chua ghi gi, thu lai cung id`() {
        assertEquals(ImportIssue.TIMEOUT, issueOf("OPERATION_TIMEOUT", 503, "STATEMENT_TIMEOUT"))
        assertEquals(ImportIssue.TIMEOUT, issueOf("OPERATION_TIMEOUT", 503))
        assertEquals(R.string.recon_err_timeout, ImportLabels.transientRes(ImportIssue.TIMEOUT))
        // 503 không có mã (nginx): lỗi chung, vẫn thử lại được.
        assertEquals(ImportIssue.GENERIC, issueOf("UNKNOWN", 503))
    }

    @Test
    fun `409 IMPORT_IN_PROGRESS theo reason`() {
        listOf("LOCK_TIMEOUT", "DEADLOCK", "SERIALIZATION_FAILURE").forEach {
            assertEquals(it, ImportIssue.LOCK_CONFLICT, issueOf("IMPORT_IN_PROGRESS", 409, it))
        }
        assertEquals(ImportIssue.IN_PROGRESS, issueOf("IMPORT_IN_PROGRESS", 409))
        assertEquals(ImportIssue.IN_PROGRESS, issueOf("IMPORT_IN_PROGRESS", 409, "REMATCH_RUNNING"))
        assertEquals(ImportIssue.IN_PROGRESS, issueOf("IMPORT_IN_PROGRESS", 409, "MA_LA"))
        assertEquals(R.string.recon_err_import_lock_conflict, ImportLabels.transientRes(ImportIssue.LOCK_CONFLICT))
    }

    @Test
    fun `409 STATE_CONFLICT khi nhap tep da rollback, thu lai duoc`() {
        listOf("PAYMENT_ALREADY_SETTLED", "UNIQUE_CONFLICT", "REFERENCE_CONFLICT").forEach {
            assertEquals(it, ImportIssue.STATE_CONFLICT, issueOf("STATE_CONFLICT", 409, it))
        }
        assertEquals(ImportIssue.STATE_CONFLICT, issueOf("STATE_CONFLICT", 409))
        assertEquals(ImportIssue.LOCK_CONFLICT, issueOf("STATE_CONFLICT", 409, "DEADLOCK"))
    }

    @Test
    fun `401 o POST imports di qua xu ly phien chung, M10 khong hien loi rieng`() {
        assertEquals(ImportIssue.SESSION_ENDED, issueOf("AUTH_TOKEN_INVALID", 401))
        assertEquals(ImportIssue.SESSION_ENDED, issueOf("AUTH_TOKEN_EXPIRED", 401))
        assertEquals(ImportIssue.SESSION_ENDED, issueOf("UNKNOWN", 401))
        assertNull(ImportLabels.transientRes(ImportIssue.SESSION_ENDED))
        assertNull(ImportLabels.pickIssueRes(ImportFailure(ImportIssue.SESSION_ENDED)))
    }

    @Test
    fun `413 theo reason - nhom qua lon hoac qua phuc tap, FILE_SIZE ROW_COUNT, va 413 cua nginx`() {
        listOf(
            "SHEET_SIZE", "SHARED_STRINGS_SIZE", "SHEET_DIMENSION", "ROW_CELLS", "XML_PART_SIZE",
            "ZIP_ENTRIES", "COMPRESSION_RATIO", "UNCOMPRESSED_SIZE", "MA_LA"
        ).forEach {
            val failure = ImportErrorMapper.map(api("IMPORT_FILE_TOO_LARGE", 413, mapOf("reason" to it, "max_bytes" to 1.0)))
            assertEquals(it, ImportIssue.FILE_TOO_LARGE, failure.issue)
            assertEquals(it, R.string.recon_imp_err_too_complex, ImportLabels.pickIssueRes(failure))
        }
        listOf("FILE_SIZE", "ROW_COUNT").forEach {
            val failure = ImportErrorMapper.map(api("IMPORT_FILE_TOO_LARGE", 413, mapOf("reason" to it)))
            assertEquals(R.string.recon_imp_err_too_large, ImportLabels.pickIssueRes(failure))
        }
        // 413 của nginx: thân HTML, không có mã, không có reason.
        val nginx = ImportErrorMapper.map(api("UNKNOWN", 413))
        assertEquals(ImportIssue.FILE_TOO_LARGE, nginx.issue)
        assertEquals(R.string.recon_imp_err_too_large_plain, ImportLabels.pickIssueRes(nginx))
        // 413 có khung API nhưng thiếu details cũng không văng.
        assertEquals(
            R.string.recon_imp_err_too_large_plain,
            ImportLabels.pickIssueRes(ImportErrorMapper.map(api("IMPORT_FILE_TOO_LARGE", 413)))
        )
    }

    @Test
    fun `loi tep 422 theo reason co chuoi rieng`() {
        assertEquals(R.string.recon_imp_err_invalid_analysis_timeout, ImportLabels.fileInvalidRes("ANALYSIS_TIMEOUT"))
        assertEquals(R.string.recon_imp_err_invalid_balance_label, ImportLabels.fileInvalidRes("BALANCE_LABEL_AMBIGUOUS"))
        assertEquals(R.string.recon_imp_err_invalid_csv, ImportLabels.fileInvalidRes("CSV_MALFORMED"))
        assertEquals(R.string.recon_imp_err_invalid_money_rows, ImportLabels.fileInvalidRes("ROW_MONEY_UNREADABLE"))
        val keys = listOf("ANALYSIS_TIMEOUT", "BALANCE_LABEL_AMBIGUOUS", "CSV_MALFORMED", "ROW_MONEY_UNREADABLE", "MACRO_NOT_ALLOWED", "ENCODING")
            .map { ImportLabels.fileInvalidRes(it) }
        assertEquals(keys.size, keys.toSet().size)
        val failure = ImportErrorMapper.map(api("IMPORT_FILE_INVALID", 422, mapOf("reason" to "ANALYSIS_TIMEOUT")))
        assertEquals(R.string.recon_imp_err_invalid_analysis_timeout, ImportLabels.pickIssueRes(failure))
    }

    @Test
    fun `dong tien hong doc so dong va ly do tu details rows, khong doc noi dung o`() {
        val details = mapOf(
            "reason" to "ROW_MONEY_UNREADABLE",
            "total_bad_rows" to 25.0,
            "rows" to listOf(
                mapOf("row" to 17.0, "reason" to "AMOUNT_INVALID", "value" to "ABC-NOI-DUNG-O"),
                mapOf("row" to 63, "reason" to "NEGATIVE_AMOUNT"),
                mapOf("reason" to "NO_AMOUNT"),
                "khong phai dong"
            )
        )
        val failure = ImportErrorMapper.map(api("IMPORT_FILE_INVALID", 422, details))
        assertEquals(listOf(ImportBadRow(17, "AMOUNT_INVALID"), ImportBadRow(63, "NEGATIVE_AMOUNT")), failure.badRows)
        assertEquals(25, failure.totalBadRows)
        assertFalse(failure.toString().contains("ABC-NOI-DUNG-O"))
    }

    @Test
    fun `dong tien hong thieu rows van khong van, bay ly do dong co bay chuoi, ma moi ra cau chung`() {
        val failure = ImportErrorMapper.map(api("IMPORT_FILE_INVALID", 422, mapOf("reason" to "ROW_MONEY_UNREADABLE")))
        assertEquals(emptyList<ImportBadRow>(), failure.badRows)
        assertNull(failure.totalBadRows)
        val seven = listOf(
            "AMOUNT_INVALID", "DECIMAL_AMOUNT", "NEGATIVE_AMOUNT", "BOTH_SIDES_SET", "NO_AMOUNT", "DIRECTION_INVALID", "BALANCE_INVALID"
        ).map { ImportLabels.invalidReasonRes(it) }
        assertEquals(7, seven.toSet().size)
        assertEquals(R.string.recon_invalid_reason_unknown, ImportLabels.invalidReasonRes("MA_MOI_CUA_BACKEND"))
        assertEquals(R.string.recon_invalid_reason_source_id_reserved, ImportLabels.invalidReasonRes("SOURCE_ID_RESERVED"))
    }

    @Test
    fun `balance_check chi con PASSED va SKIPPED, gia tri la coi nhu SKIPPED`() {
        assertEquals(setOf("PASSED", "SKIPPED"), BalanceCheck.entries.map { it.name }.toSet())
        assertEquals(BalanceCheck.SKIPPED, BalanceCheck.fromCode("BALANCE_CHECK_NEW"))
    }
}

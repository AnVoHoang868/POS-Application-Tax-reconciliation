package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.reconciliation.FileCheckError
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ánh xạ mã lỗi của POST /reconciliation/imports sang trạng thái màn hình, và mã lý do dòng lỗi sang chuỗi. */
class ImportErrorMapperTest {

    private fun api(code: String, status: Int = 422, details: Map<String, Any?>? = null) =
        AppError.Api(httpStatus = status, code = code, message = "bất kỳ chuỗi tiếng Việt nào", details = details)

    @Test
    fun `moi ma loi cua spec duoc anh xa theo error code`() {
        val expected = mapOf(
            "IMPORT_FILE_INVALID" to ImportIssue.FILE_INVALID,
            "IMPORT_FILE_TOO_LARGE" to ImportIssue.FILE_TOO_LARGE,
            "IMPORT_MAPPING_REQUIRED" to ImportIssue.MAPPING_REQUIRED,
            "IMPORT_ACCOUNT_NOT_BANK" to ImportIssue.ACCOUNT_NOT_BANK,
            "IMPORT_ACCOUNT_MISMATCH" to ImportIssue.ACCOUNT_MISMATCH,
            "IMPORT_BALANCE_MISMATCH" to ImportIssue.BALANCE_MISMATCH,
            "IMPORT_IN_PROGRESS" to ImportIssue.IN_PROGRESS,
            "DUPLICATE_REQUEST" to ImportIssue.DUPLICATE_REQUEST,
            "ENTITLEMENT_REQUIRED" to ImportIssue.ENTITLEMENT_REQUIRED,
            "SUBSCRIPTION_READ_ONLY" to ImportIssue.SUBSCRIPTION_READ_ONLY,
            "PERMISSION_DENIED" to ImportIssue.PERMISSION_DENIED,
            "NOT_FOUND" to ImportIssue.ACCOUNT_UNAVAILABLE,
            "VALIDATION_FAILED" to ImportIssue.INVALID_MAPPING
        )
        expected.forEach { (code, issue) ->
            assertEquals("mã $code", issue, ImportErrorMapper.map(api(code)).issue)
        }
    }

    @Test
    fun `khong so chuoi thong bao chi dua vao ma`() {
        val a = AppError.Api(422, "IMPORT_ACCOUNT_MISMATCH", "Số tài khoản trong tệp khác với tài khoản đã chọn")
        val b = AppError.Api(422, "IMPORT_ACCOUNT_MISMATCH", "thông điệp khác hoàn toàn")
        assertEquals(ImportErrorMapper.map(a), ImportErrorMapper.map(b))
    }

    @Test
    fun `413 voi ma la van la tep qua lon`() {
        assertEquals(ImportIssue.FILE_TOO_LARGE, ImportErrorMapper.map(api("UNKNOWN", status = 413)).issue)
        assertEquals(ImportIssue.FILE_TOO_LARGE, ImportErrorMapper.map(api("IMPORT_FILE_TOO_LARGE", status = 413)).issue)
    }

    @Test
    fun `ma la hoac 501 chua ho tro ghi thanh loi chung`() {
        assertEquals(ImportIssue.GENERIC, ImportErrorMapper.map(api("SOMETHING_NEW", 400)).issue)
        assertEquals(ImportIssue.GENERIC, ImportErrorMapper.map(api("IMPORT_WRITE_NOT_SUPPORTED", 501)).issue)
        assertEquals(ImportIssue.GENERIC, ImportErrorMapper.map(api("INTERNAL_ERROR", 500)).issue)
    }

    @Test
    fun `mat mang va loi khong ro`() {
        assertEquals(ImportIssue.NETWORK, ImportErrorMapper.map(AppError.Network()).issue)
        assertEquals(ImportIssue.GENERIC, ImportErrorMapper.map(AppError.Unknown(IOException("x"))).issue)
    }

    @Test
    fun `lech so du lay so dong dau tien lech tu details row`() {
        // Moshi đọc số JSON thành Double.
        assertEquals(42, ImportErrorMapper.map(api("IMPORT_BALANCE_MISMATCH", details = mapOf("row" to 42.0, "check" to "CHAIN"))).row)
        assertEquals(7, ImportErrorMapper.map(api("IMPORT_BALANCE_MISMATCH", details = mapOf("row" to 7))).row)
        assertNull(ImportErrorMapper.map(api("IMPORT_BALANCE_MISMATCH", details = mapOf("check" to "TOTAL"))).row)
        assertNull(ImportErrorMapper.map(api("IMPORT_BALANCE_MISMATCH")).row)
        assertNull(ImportErrorMapper.map(api("IMPORT_BALANCE_MISMATCH", details = mapOf("row" to "abc"))).row)
    }

    @Test
    fun `tep khong hop le giu ma ly do cua may chu`() {
        val failure = ImportErrorMapper.map(api("IMPORT_FILE_INVALID", details = mapOf("reason" to "UNSUPPORTED_FORMAT")))
        assertEquals("UNSUPPORTED_FORMAT", failure.reasonCode)
        assertNull(ImportErrorMapper.map(api("IMPORT_FILE_INVALID")).reasonCode)
    }

    @Test
    fun `loi kiem tep phia may duoc anh xa du bon loai`() {
        assertEquals(ImportIssue.FILE_TYPE, ImportErrorMapper.fromFileCheck(FileCheckError.TYPE))
        assertEquals(ImportIssue.FILE_SIZE, ImportErrorMapper.fromFileCheck(FileCheckError.SIZE))
        assertEquals(ImportIssue.FILE_EMPTY, ImportErrorMapper.fromFileCheck(FileCheckError.EMPTY))
        assertEquals(ImportIssue.FILE_UNREADABLE, ImportErrorMapper.fromFileCheck(FileCheckError.UNREADABLE))
    }

    @Test
    fun `loi o buoc chon tep co chuoi rieng, loi o buoc xem truoc khong co`() {
        ImportIssue.entries.filter { it.atPickStep }.forEach { issue ->
            assertTrue("$issue phải có chuỗi ở bước chọn tệp", ImportLabels.pickIssueRes(ImportFailure(issue)) != null)
        }
        ImportIssue.entries.filter { !it.atPickStep }.forEach { issue ->
            assertNull("$issue không thuộc bước chọn tệp", ImportLabels.pickIssueRes(ImportFailure(issue)))
        }
    }

    @Test
    fun `moi ma ly do dong loi cua may chu duoc dich sang chuoi rieng`() {
        val codes = listOf(
            "DATE_INVALID", "AMOUNT_INVALID", "DECIMAL_AMOUNT", "BOTH_SIDES_SET", "NO_AMOUNT",
            "DIRECTION_INVALID", "BALANCE_INVALID", "TOO_LONG", "NO_DEDUP_KEY", "SOURCE_ID_CONFLICT",
            "NEGATIVE_AMOUNT", "SOURCE_ID_RESERVED"
        )
        val resources = codes.map { ImportLabels.invalidReasonRes(it) }
        assertEquals("mỗi mã một chuỗi riêng", codes.size, resources.toSet().size)
        resources.forEach { assertTrue(it != R.string.recon_invalid_reason_unknown) }
        assertEquals(R.string.recon_invalid_reason_date_invalid, ImportLabels.invalidReasonRes("date_invalid"))
        assertEquals(R.string.recon_invalid_reason_date_invalid, ImportLabels.invalidReasonRes(" DATE_INVALID "))
    }

    @Test
    fun `ma ly do la hoac rong dung chuoi chung, khong lo ma tho`() {
        assertEquals(R.string.recon_invalid_reason_unknown, ImportLabels.invalidReasonRes("SOMETHING_NEW"))
        assertEquals(R.string.recon_invalid_reason_unknown, ImportLabels.invalidReasonRes(""))
        assertEquals(R.string.recon_invalid_reason_unknown, ImportLabels.invalidReasonRes(null))
        // Chuỗi tiếng Việt cũ của máy chủ cũng không được so khớp.
        assertEquals(R.string.recon_invalid_reason_unknown, ImportLabels.invalidReasonRes("Ngày không hợp lệ"))
    }

    @Test
    fun `ly do tep khong hop le dung chuoi huong dan, mac dinh la chuoi chung`() {
        assertEquals(R.string.recon_imp_err_invalid_unsupported, ImportLabels.fileInvalidRes("UNSUPPORTED_FORMAT"))
        assertEquals(R.string.recon_imp_err_invalid_macro, ImportLabels.fileInvalidRes("MACRO_NOT_ALLOWED"))
        assertEquals(R.string.recon_imp_err_invalid_encoding, ImportLabels.fileInvalidRes("ENCODING"))
        assertEquals(R.string.recon_imp_err_invalid_empty, ImportLabels.fileInvalidRes("EMPTY_FILE"))
        assertEquals(R.string.recon_imp_err_invalid_csv, ImportLabels.fileInvalidRes("CSV_MALFORMED"))
        assertEquals(R.string.recon_imp_err_invalid, ImportLabels.fileInvalidRes("UNREADABLE"))
        assertEquals(R.string.recon_imp_err_invalid, ImportLabels.fileInvalidRes("MA_LA_MOI"))
        assertEquals(R.string.recon_imp_err_invalid, ImportLabels.fileInvalidRes(null))
    }

    @Test
    fun `canh bao cua may chu chi hien ma co the xu ly`() {
        assertEquals(R.string.recon_prev_warning_account_not_in_file, ImportLabels.warningRes("ACCOUNT_NUMBER_NOT_IN_FILE"))
        // Đã có thẻ kiểm số dư nên không lặp lại.
        assertNull(ImportLabels.warningRes("BALANCE_CHECK_SKIPPED"))
        assertNull(ImportLabels.warningRes("BALANCE_CHECK_PARTIAL"))
        assertNull(ImportLabels.warningRes("MA_LA"))
    }

    @Test
    fun `so dong co dau cham ngan nghin`() {
        assertEquals("0", ImportLabels.formatCount(0))
        assertEquals("143", ImportLabels.formatCount(143))
        assertEquals("5.000", ImportLabels.formatCount(5000))
        assertEquals("1.234.567", ImportLabels.formatCount(1_234_567))
    }

    @Test
    fun `429 theo reason, ma la hoac 429 khong details la thao tac qua nhanh`() {
        assertEquals(ImportIssue.QUEUE_FULL, ImportErrorMapper.map(api("RATE_LIMITED", 429, mapOf("reason" to "IMPORT_QUEUE_FULL"))).issue)
        assertEquals(ImportIssue.RATE_LIMITED, ImportErrorMapper.map(api("MA_LA", 429)).issue)
        assertEquals(ImportIssue.FILE_TOO_LARGE, ImportErrorMapper.map(api("MA_LA", 413)).issue)
    }

    @Test
    fun `dong tien hong cua backend la ROW_MONEY_UNREADABLE, spec cu MONEY_ROWS_INVALID van duoc nhan`() {
        assertEquals(R.string.recon_imp_err_invalid_money_rows, ImportLabels.fileInvalidRes("ROW_MONEY_UNREADABLE"))
        assertEquals(R.string.recon_imp_err_invalid_money_rows, ImportLabels.fileInvalidRes("MONEY_ROWS_INVALID"))
        val failure = ImportErrorMapper.map(api("IMPORT_FILE_INVALID", 422, mapOf("reason" to "ROW_MONEY_UNREADABLE", "rows" to listOf(mapOf("row" to 17, "reason" to "AMOUNT_INVALID")))))
        assertEquals(ImportIssue.FILE_INVALID, failure.issue)
        assertEquals("ROW_MONEY_UNREADABLE", failure.reasonCode)
    }
}

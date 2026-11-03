package com.pos.tax.reconciliation.ui.feature.reconciliation.common

import com.pos.tax.reconciliation.core.result.AppError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ánh xạ mã lỗi M10 sang [ReconIssue] theo `error.code` và `details.reason`, không theo chuỗi thông báo tiếng Việt. */
class ReconErrorMapperTest {

    private fun api(code: String, status: Int = 422, details: Map<String, Any?>? = null, message: String = "thông điệp không dùng để so sánh") =
        AppError.Api(httpStatus = status, code = code, message = message, details = details)

    private fun issue(error: AppError, write: Boolean = false) = ReconErrorMapper.map(error, write).issue

    @Test
    fun `ma loi toan cuc`() {
        assertEquals(ReconIssue.ENTITLEMENT_REQUIRED, issue(api("ENTITLEMENT_REQUIRED", 403)))
        assertEquals(ReconIssue.SUBSCRIPTION_READ_ONLY, issue(api("SUBSCRIPTION_READ_ONLY", 403)))
        assertEquals(ReconIssue.PERMISSION_DENIED, issue(api("PERMISSION_DENIED", 403)))
        assertEquals(ReconIssue.NOT_FOUND, issue(api("NOT_FOUND", 404)))
    }

    @Test
    fun `resolve - da xu ly, khoan khong cho, khoan khac tai khoan, danh muc ngung dung`() {
        assertEquals(ReconIssue.ALREADY_RESOLVED, issue(api("RECONCILIATION_ALREADY_RESOLVED", 409)))
        assertEquals(ReconIssue.PAYMENT_NOT_PENDING, issue(api("PAYMENT_NOT_PENDING", 409)))
        assertEquals(ReconIssue.PAYMENT_ACCOUNT_MISMATCH, issue(api("PAYMENT_ACCOUNT_MISMATCH", 422)))
        assertEquals(ReconIssue.CATEGORY_INACTIVE, issue(api("EXPENSE_CATEGORY_INACTIVE", 422)))
    }

    @Test
    fun `RESOLUTION_NOT_ALLOWED theo ly do`() {
        fun notAllowed(reason: String?, extra: Map<String, Any?> = emptyMap()) =
            api("RESOLUTION_NOT_ALLOWED", 422, if (reason == null) null else mapOf<String, Any?>("reason" to reason) + extra)
        assertEquals(ReconIssue.NOT_ALLOWED, issue(notAllowed("ACTION_NOT_ALLOWED_FOR_RESULT")))
        assertEquals(ReconIssue.INVOICE_NOT_PENDING, issue(notAllowed("INVOICE_NOT_PENDING")))
        assertEquals(ReconIssue.PAYMENT_ACCOUNT_MISMATCH, issue(notAllowed("PAYMENT_ACCOUNT_MISMATCH")))
        assertEquals(ReconIssue.NOT_ALLOWED, issue(notAllowed(null)))
        assertEquals(ReconIssue.NOT_ALLOWED, issue(notAllowed("LY_DO_MOI")))
    }

    @Test
    fun `AMOUNT_MISMATCH mang theo so tien expected va actual do may chu tra`() {
        val failure = ReconErrorMapper.map(
            api("RESOLUTION_NOT_ALLOWED", 422, mapOf("reason" to "AMOUNT_MISMATCH", "expected" to 279000.0, "actual" to 259000)),
            isWrite = true
        )
        assertEquals(ReconIssue.AMOUNT_MISMATCH, failure.issue)
        assertEquals(279000L, failure.expected)
        assertEquals(259000L, failure.actual)
        val noNumbers = ReconErrorMapper.map(api("RESOLUTION_NOT_ALLOWED", 422, mapOf("reason" to "AMOUNT_MISMATCH")))
        assertEquals(ReconIssue.AMOUNT_MISMATCH, noNumbers.issue)
        assertNull(noNumbers.expected)
    }

    @Test
    fun `STATE_CONFLICT LOCK_TIMEOUT la khoa ban, chua ghi gi`() {
        assertEquals(ReconIssue.LOCK_TIMEOUT, issue(api("STATE_CONFLICT", 409, mapOf("reason" to "LOCK_TIMEOUT"))))
    }

    @Test
    fun `VALIDATION_FAILED theo ten truong`() {
        fun fields(vararg names: String) = api("VALIDATION_FAILED", 400, mapOf("fields" to names.map { mapOf("field" to it, "message" to "x") }))
        assertEquals(ReconIssue.VALIDATION_NOTE, issue(fields("note")))
        assertEquals(ReconIssue.VALIDATION_NOTE, issue(fields("body.note")))
        assertEquals(ReconIssue.VALIDATION_PAYMENT, issue(fields("payment_id")))
        assertEquals(ReconIssue.VALIDATION_CATEGORY, issue(fields("category_id")))
        assertEquals(ReconIssue.VALIDATION_OTHER, issue(fields("cursor")))
        assertEquals(ReconIssue.VALIDATION_OTHER, issue(api("VALIDATION_FAILED", 400)))
    }

    @Test
    fun `khong so sanh chuoi thong bao tieng Viet`() {
        // Cùng thông điệp "đã xử lý" nhưng mã khác nhau thì kết quả theo mã.
        assertEquals(ReconIssue.GENERIC, issue(api("MA_LA", 400, message = "Giao dịch này đã được xử lý trước đó")))
        assertEquals(ReconIssue.ALREADY_RESOLVED, issue(api("RECONCILIATION_ALREADY_RESOLVED", 409, message = "abc")))
    }

    @Test
    fun `loi mang va 5xx - doc la loi mang, ghi la chua ro ket qua`() {
        assertEquals(ReconIssue.NETWORK, issue(AppError.Network()))
        assertEquals(ReconIssue.UNKNOWN_OUTCOME, issue(AppError.Network(), write = true))
        assertEquals(ReconIssue.GENERIC, issue(AppError.Unknown(RuntimeException())))
        assertEquals(ReconIssue.UNKNOWN_OUTCOME, issue(AppError.Unknown(RuntimeException()), write = true))
        assertEquals(ReconIssue.UNKNOWN_OUTCOME, issue(api("INTERNAL_ERROR", 500), write = true))
        assertEquals(ReconIssue.UNKNOWN_OUTCOME, issue(api("UNKNOWN", 503), write = true))
        assertEquals(ReconIssue.GENERIC, issue(api("INTERNAL_ERROR", 500), write = false))
        assertEquals(ReconIssue.RATE_LIMITED, issue(api("RATE_LIMITED", 429)))
        assertEquals(ReconIssue.RATE_LIMITED, issue(api("KHAC", 429)))
    }

    @Test
    fun `STATE_CONFLICT bang quyet dinh theo reason - khoa thi thu lai, trang thai doi thi lam moi`() {
        fun conflict(reason: String?) = issue(api("STATE_CONFLICT", 409, reason?.let { mapOf("reason" to it) }), write = true)
        assertEquals(ReconIssue.LOCK_TIMEOUT, conflict("LOCK_TIMEOUT"))
        assertEquals(ReconIssue.LOCK_TIMEOUT, conflict("DEADLOCK"))
        assertEquals(ReconIssue.LOCK_TIMEOUT, conflict("SERIALIZATION_FAILURE"))
        assertEquals(ReconIssue.STATE_CHANGED, conflict("PAYMENT_ALREADY_SETTLED"))
        assertEquals(ReconIssue.STATE_CHANGED, conflict("UNIQUE_CONFLICT"))
        assertEquals(ReconIssue.STATE_CHANGED, conflict("REFERENCE_CONFLICT"))
        // Reason lạ hoặc vắng: làm mới chi tiết cho an toàn.
        assertEquals(ReconIssue.STATE_CHANGED, conflict("MA_LA"))
        assertEquals(ReconIssue.STATE_CHANGED, conflict(null))
    }

    @Test
    fun `PAYMENT_NOT_PENDING giu nhu cu, khong lan sang STATE_CONFLICT`() {
        assertEquals(ReconIssue.PAYMENT_NOT_PENDING, issue(api("PAYMENT_NOT_PENDING", 409), write = true))
    }

    @Test
    fun `503 OPERATION_TIMEOUT khi ghi la chac chua ghi gi, khong phai chua ro ket qua`() {
        val timeout = api("OPERATION_TIMEOUT", 503, mapOf("reason" to "STATEMENT_TIMEOUT"))
        assertEquals(ReconIssue.TIMEOUT, issue(timeout, write = true))
        assertEquals(ReconIssue.GENERIC, issue(timeout, write = false))
    }

    @Test
    fun `mang dut va 5xx khong co ma van la chua ro ket qua khi ghi`() {
        assertEquals(ReconIssue.UNKNOWN_OUTCOME, issue(api("UNKNOWN", 503), write = true))
        assertEquals(ReconIssue.UNKNOWN_OUTCOME, issue(api("UNKNOWN", 502), write = true))
        assertEquals(ReconIssue.UNKNOWN_OUTCOME, issue(AppError.Network(), write = true))
    }

    @Test
    fun `429 cua nginx khong co details la thao tac qua nhanh`() {
        assertEquals(ReconIssue.RATE_LIMITED, issue(api("RATE_LIMITED", 429), write = true))
        assertEquals(ReconIssue.RATE_LIMITED, issue(api("UNKNOWN", 429), write = true))
    }
}

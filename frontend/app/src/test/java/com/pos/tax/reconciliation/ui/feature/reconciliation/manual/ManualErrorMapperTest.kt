package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.ui.feature.reconciliation.apiErr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ánh xạ mã lỗi POST /bank-transactions sang vị trí hiển thị; chỉ dựa vào `error.code`, `details.reason` và mã HTTP. */
class ManualErrorMapperTest {

    private fun map(code: String, status: Int, details: Map<String, Any?>? = null) =
        ManualErrorMapper.map(apiErr(code, status, details))

    private fun validation(vararg names: String) =
        mapOf("fields" to names.map { mapOf("field" to it, "message" to "x") })

    @Test
    fun `mat mang va loi khong ro la chua ro ket qua`() {
        assertEquals(ManualFailure.UnknownOutcome, ManualErrorMapper.map(AppError.Network()))
        assertEquals(ManualFailure.UnknownOutcome, ManualErrorMapper.map(AppError.Unknown(RuntimeException("x"))))
    }

    @Test
    fun `5xx khong co ma doc duoc hoac INTERNAL_ERROR la chua ro ket qua`() {
        assertEquals(ManualFailure.UnknownOutcome, map("UNKNOWN", 502))
        assertEquals(ManualFailure.UnknownOutcome, map("UNKNOWN", 503))
        assertEquals(ManualFailure.UnknownOutcome, map("INTERNAL_ERROR", 500))
    }

    @Test
    fun `503 OPERATION_TIMEOUT la chac chua ghi, thu lai duoc`() {
        assertEquals(ManualFailure.Form(ManualIssue.TIMEOUT, retryable = true), map("OPERATION_TIMEOUT", 503))
    }

    @Test
    fun `409 IMPORT_IN_PROGRESS la tai khoan dang nhap tep, thu lai duoc`() {
        assertEquals(ManualFailure.Form(ManualIssue.IMPORT_IN_PROGRESS, retryable = true), map("IMPORT_IN_PROGRESS", 409))
    }

    @Test
    fun `409 DUPLICATE_REQUEST SOURCE_ID_EXISTS di vao o Ma giao dich, cung id khac noi dung la khoi loi`() {
        assertEquals(
            ManualFailure.Field(ManualField.SOURCE_ID, FieldReason.SOURCE_ID_EXISTS),
            map("DUPLICATE_REQUEST", 409, mapOf("id" to "x", "reason" to "SOURCE_ID_EXISTS"))
        )
        assertEquals(
            ManualFailure.Form(ManualIssue.DUPLICATE_ID, retryable = false),
            map("DUPLICATE_REQUEST", 409, mapOf("id" to "x"))
        )
        assertEquals(ManualFailure.Form(ManualIssue.DUPLICATE_ID, retryable = false), map("DUPLICATE_REQUEST", 409))
    }

    @Test
    fun `422 IMPORT_ACCOUNT_NOT_BANK di vao o Tai khoan`() {
        assertEquals(
            ManualFailure.Field(ManualField.ACCOUNT, FieldReason.ACCOUNT_NOT_BANK),
            map("IMPORT_ACCOUNT_NOT_BANK", 422)
        )
    }

    @Test
    fun `404 la khong tim thay tai khoan, khong thu lai`() {
        assertEquals(ManualFailure.Form(ManualIssue.NOT_FOUND, retryable = false), map("NOT_FOUND", 404))
    }

    @Test
    fun `400 VALIDATION_FAILED gan dung o theo ten truong, bo tien to`() {
        val f = map("VALIDATION_FAILED", 400, validation("body.amount", "transaction_time", "description")) as ManualFailure.Validation
        assertEquals(setOf(ManualField.AMOUNT, ManualField.TIME, ManualField.DESCRIPTION), f.fields)
        assertEquals(false, f.generic)
    }

    @Test
    fun `VALIDATION_FAILED co truong la hoac khong neu truong thi them khoi loi chung`() {
        val unknown = map("VALIDATION_FAILED", 400, validation("amount", "transaction_type")) as ManualFailure.Validation
        assertEquals(setOf(ManualField.AMOUNT), unknown.fields)
        assertTrue(unknown.generic)
        val none = map("VALIDATION_FAILED", 400) as ManualFailure.Validation
        assertTrue(none.fields.isEmpty())
        assertTrue(none.generic)
    }

    @Test
    fun `cac ma 403 toan cuc`() {
        assertEquals(ManualFailure.PermissionDenied, map("PERMISSION_DENIED", 403))
        assertEquals(ManualFailure.EntitlementRequired, map("ENTITLEMENT_REQUIRED", 403))
        assertEquals(ManualFailure.ReadOnly, map("SUBSCRIPTION_READ_ONLY", 403))
    }

    @Test
    fun `ma la 429 409 503 duoc chiu bang thong bao chung co Thu lai`() {
        assertEquals(ManualFailure.Form(ManualIssue.BUSY, retryable = true), map("IMPORT_STORE_BUSY", 429))
        assertEquals(ManualFailure.Form(ManualIssue.BUSY, retryable = true), map("RATE_LIMITED", 429))
        assertEquals(ManualFailure.Form(ManualIssue.BUSY, retryable = true), map("DEADLOCK_DETECTED", 409))
        assertEquals(ManualFailure.Form(ManualIssue.BUSY, retryable = true), map("DB_BUSY", 503))
        assertEquals(ManualFailure.Form(ManualIssue.GENERIC, retryable = true), map("SOMETHING_NEW", 418))
        assertEquals(ManualFailure.UnknownOutcome, map("SOMETHING_NEW", 500))
    }

    @Test
    fun `khong so sanh thong bao tieng Viet cua may chu`() {
        // Cùng thông báo nhưng mã khác thì kết quả khác: thông báo không tham gia phân loại.
        val a = ManualErrorMapper.map(AppError.Api(409, "IMPORT_IN_PROGRESS", "Mã giao dịch này đã được dùng với nội dung khác", null))
        val b = ManualErrorMapper.map(AppError.Api(409, "DUPLICATE_REQUEST", "Đang có lần nhập sao kê khác", null))
        assertEquals(ManualFailure.Form(ManualIssue.IMPORT_IN_PROGRESS, retryable = true), a)
        assertEquals(ManualFailure.Form(ManualIssue.DUPLICATE_ID, retryable = false), b)
    }

    @Test
    fun `409 IMPORT_IN_PROGRESS theo reason - khoa thi thu lai sau vai giay, con lai la tai khoan dang nhap tep`() {
        val lock = ManualFailure.Form(ManualIssue.LOCK_CONFLICT, retryable = true)
        listOf("LOCK_TIMEOUT", "DEADLOCK", "SERIALIZATION_FAILURE").forEach {
            assertEquals(it, lock, map("IMPORT_IN_PROGRESS", 409, mapOf("reason" to it)))
        }
        val inProgress = ManualFailure.Form(ManualIssue.IMPORT_IN_PROGRESS, retryable = true)
        assertEquals(inProgress, map("IMPORT_IN_PROGRESS", 409, mapOf("reason" to "REMATCH_RUNNING")))
        assertEquals(inProgress, map("IMPORT_IN_PROGRESS", 409, mapOf("reason" to "MA_LA")))
        assertEquals(inProgress, map("IMPORT_IN_PROGRESS", 409))
    }

    @Test
    fun `409 STATE_CONFLICT chua ghi, thu lai cung id`() {
        val state = ManualFailure.Form(ManualIssue.STATE_CONFLICT, retryable = true)
        listOf("PAYMENT_ALREADY_SETTLED", "UNIQUE_CONFLICT", "REFERENCE_CONFLICT").forEach {
            assertEquals(it, state, map("STATE_CONFLICT", 409, mapOf("reason" to it)))
        }
        assertEquals(state, map("STATE_CONFLICT", 409))
        assertEquals(ManualFailure.Form(ManualIssue.LOCK_CONFLICT, retryable = true), map("STATE_CONFLICT", 409, mapOf("reason" to "DEADLOCK")))
    }

    @Test
    fun `503 OPERATION_TIMEOUT co reason STATEMENT_TIMEOUT van la chua ghi gi`() {
        assertEquals(
            ManualFailure.Form(ManualIssue.TIMEOUT, retryable = true),
            map("OPERATION_TIMEOUT", 503, mapOf("reason" to "STATEMENT_TIMEOUT"))
        )
    }
}

package com.pos.tax.reconciliation.ui.feature.cashbook.form

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Ánh xạ mã lỗi M9 sang vị trí hiển thị (thuần Kotlin). */
class ExpenseSubmitErrorMapperTest {

    @Test
    fun `mat mang hoi 5xx va loi la deu la ket qua khong xac dinh`() {
        assertEquals(SubmitFailure.UnknownOutcome, ExpenseSubmitErrorMapper.map(AppError.Network()))
        assertEquals(SubmitFailure.UnknownOutcome, ExpenseSubmitErrorMapper.map(AppError.Unknown(RuntimeException("x"))))
        assertEquals(SubmitFailure.UnknownOutcome, ExpenseSubmitErrorMapper.map(apiError("INTERNAL_ERROR", 503)))
    }

    @Test
    fun `thieu so du la loi o so tien, viền o tai khoan va khong mang du lieu so du`() {
        val f = ExpenseSubmitErrorMapper.map(
            apiError(CashbookErrorCode.BALANCE_INSUFFICIENT, details = mapOf("required" to 5_000_001.0), message = "thiếu 5000001")
        )
        assertEquals(SubmitFailure.Field(FormField.AMOUNT, R.string.m9_form_err_balance, highlightAccount = true), f)
        assertFalse(f.toString().contains("5000001"))
    }

    @Test
    fun `danh muc ngung va tai khoan dong bo chon va tai lai`() {
        assertEquals(
            SubmitFailure.Field(FormField.CATEGORY, R.string.m9_form_err_category_inactive, clearCategory = true, reloadLists = true),
            ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.CATEGORY_INACTIVE))
        )
        assertEquals(
            SubmitFailure.Field(FormField.ACCOUNT, R.string.m9_form_err_account_closed, clearAccount = true, reloadLists = true),
            ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.ACCOUNT_CLOSED))
        )
    }

    @Test
    fun `cac ma con lai`() {
        assertEquals(SubmitFailure.Field(FormField.AMOUNT, R.string.m9_form_err_amount_invalid), ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.AMOUNT_INVALID, 400)))
        assertEquals(SubmitFailure.Field(FormField.TIME, R.string.m9_form_err_time_range), ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.TIME_OUT_OF_RANGE)))
        assertEquals(SubmitFailure.NotFound, ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.NOT_FOUND, 404)))
        assertEquals(SubmitFailure.Duplicate, ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.DUPLICATE_REQUEST, 409)))
        assertEquals(SubmitFailure.PermissionDenied, ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.PERMISSION_DENIED, 403)))
        assertEquals(SubmitFailure.ReadOnly, ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.SUBSCRIPTION_READ_ONLY, 403)))
        assertEquals(SubmitFailure.Generic, ExpenseSubmitErrorMapper.map(apiError("SOMETHING_ELSE", 400)))
    }

    @Test
    fun `VALIDATION_FAILED tach o theo fields va nhan ra truong la`() {
        val details = mapOf("fields" to listOf(mapOf("field" to "body.amount", "message" to "x"), mapOf("field" to "zzz", "message" to "y")))
        val v = ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.VALIDATION_FAILED, 400, details)) as SubmitFailure.Validation
        assertEquals(setOf(FormField.AMOUNT), v.fields)
        assertEquals(true, v.generic)
        val none = ExpenseSubmitErrorMapper.map(apiError(CashbookErrorCode.VALIDATION_FAILED, 400)) as SubmitFailure.Validation
        assertEquals(true, none.generic)
    }
}

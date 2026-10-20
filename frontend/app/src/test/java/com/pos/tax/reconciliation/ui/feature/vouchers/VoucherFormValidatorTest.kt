package com.pos.tax.reconciliation.ui.feature.vouchers

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.ui.common.FieldError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoucherFormValidatorTest {

    private val valid = VoucherFormUiState(
        canWrite = true, code = "SALE10", discountType = DiscountType.PERCENT, value = "10",
        startPick = 1_000L, endPick = 2_000L
    )

    @Test
    fun `form hop le`() {
        assertTrue(VoucherFormValidator.validate(valid).isValid)
        assertTrue(valid.canSubmit)
    }

    @Test
    fun `ma bat buoc va chi gom chu so gach`() {
        assertEquals(FieldError.Res(R.string.m4_voucher_error_code_required), VoucherFormValidator.code(""))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_code_format), VoucherFormValidator.code("SALE 10"))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_code_format), VoucherFormValidator.code("GIẢM10"))
        assertNull(VoucherFormValidator.code("SALE_10-A"))
    }

    @Test
    fun `phan tram phai tu 1 den 100`() {
        val percent = DiscountType.PERCENT
        assertEquals(FieldError.Res(R.string.m4_voucher_error_value_required), VoucherFormValidator.value(percent, ""))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_percent_range), VoucherFormValidator.value(percent, "0"))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_percent_range), VoucherFormValidator.value(percent, "101"))
        assertNull(VoucherFormValidator.value(percent, "1"))
        assertNull(VoucherFormValidator.value(percent, "100"))
    }

    @Test
    fun `so tien co dinh phai lon hon 0 va khong gioi han tren 100`() {
        val fixed = DiscountType.FIXED_AMOUNT
        assertEquals(FieldError.Res(R.string.m4_voucher_error_value_min), VoucherFormValidator.value(fixed, "0"))
        assertNull(VoucherFormValidator.value(fixed, "50000"))
    }

    @Test
    fun `gioi han luot dung de trong la khong gioi han, co gia tri thi tu 1`() {
        assertNull(VoucherFormValidator.limit(""))
        assertNull(VoucherFormValidator.limit("1"))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_limit_min), VoucherFormValidator.limit("0"))
    }

    @Test
    fun `ngay ket thuc phai co va khong truoc ngay bat dau`() {
        assertEquals(FieldError.Res(R.string.m4_voucher_error_end_required), VoucherFormValidator.endDate(1L, null))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_date_order), VoucherFormValidator.endDate(2_000L, 1_000L))
        assertNull(VoucherFormValidator.endDate(1_000L, 1_000L))
        assertNull(VoucherFormValidator.endDate(null, 1_000L))
    }

    @Test
    fun `thieu ngay bat dau thi khong luu duoc`() {
        val s = valid.copy(startPick = null)
        assertEquals(FieldError.Res(R.string.m4_voucher_error_start_required), VoucherFormValidator.validate(s).startDate)
        assertFalse(s.canSubmit)
    }

    @Test
    fun `dang luu hoac khong co quyen thi nut luu tat`() {
        assertFalse(valid.copy(isSaving = true).canSubmit)
        assertFalse(valid.copy(canWrite = false).canSubmit)
        assertFalse(valid.copy(isLoading = true).canSubmit)
    }

    @Test
    fun `ma ly do cua validate duoc anh xa sang chuoi`() {
        assertEquals(R.string.m4_voucher_reason_expired, voucherReasonRes("VOUCHER_EXPIRED"))
        assertEquals(R.string.m4_voucher_reason_min_order, voucherReasonRes("VOUCHER_MIN_ORDER_NOT_MET"))
        assertEquals(R.string.m4_voucher_reason_customer_limit, voucherReasonRes("VOUCHER_CUSTOMER_LIMIT_EXCEEDED"))
        assertEquals(R.string.m4_voucher_reason_unknown, voucherReasonRes("MA_LA"))
        assertEquals(R.string.m4_voucher_reason_unknown, voucherReasonRes(null))
    }
}

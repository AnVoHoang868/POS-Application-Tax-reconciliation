package com.pos.tax.reconciliation.ui.feature.vouchers

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.voucher.VoucherCheck
import com.pos.tax.reconciliation.ui.feature.vouchers.components.VoucherApplyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoucherApplyStateTest {

    @Test
    fun `nhap ma tu viet hoa va bo ky tu la`() {
        val s = VoucherApplyState().withCode("sale 10!")
        assertEquals("SALE10", s.code)
        assertTrue(s.canApply)
        assertFalse(VoucherApplyState().canApply)
    }

    @Test
    fun `ket qua hop le duoc ap dung`() {
        val check = VoucherCheck(true, 20_000L, null, null, "v1", "SALE10")
        val s = VoucherApplyState(code = "SALE10").checking().withResult(check)
        assertEquals(check, s.applied)
        assertNull(s.errorRes)
        assertFalse(s.isChecking)
    }

    @Test
    fun `ket qua khong hop le hien ly do va giu ma`() {
        val check = VoucherCheck(false, 0, "VOUCHER_EXPIRED", "het han", null, null)
        val s = VoucherApplyState(code = "SALE10").checking().withResult(check)
        assertNull(s.applied)
        assertEquals(R.string.m4_voucher_reason_expired, s.errorRes)
        assertEquals("SALE10", s.code)
    }

    @Test
    fun `go lai ma thi xoa loi cu`() {
        val failed = VoucherApplyState(code = "A").withFailure()
        assertEquals(R.string.m4_voucher_reason_unknown, failed.errorRes)
        assertNull(failed.withCode("AB").errorRes)
    }

    @Test
    fun `bo ma dua ve trang thai ban dau`() {
        val applied = VoucherApplyState(code = "A", applied = VoucherCheck(true, 1, null, null, null, "A"))
        assertEquals(VoucherApplyState(), applied.removed())
    }
}

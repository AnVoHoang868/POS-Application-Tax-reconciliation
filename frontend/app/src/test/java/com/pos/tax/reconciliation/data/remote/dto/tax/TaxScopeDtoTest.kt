package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.domain.model.tax.ScopeReason
import com.pos.tax.reconciliation.domain.model.tax.ScopeStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phạm vi hỗ trợ lấy từ máy chủ; thiếu trường thì coi như trong phạm vi với quý và thông báo năm. */
class TaxScopeDtoTest {

    @Test
    fun `thieu truong thi mac dinh trong pham vi voi quy va thong bao nam`() {
        val s = scopeOf(null, null, null)
        assertEquals(ScopeStatus.IN_SCOPE, s.status)
        assertTrue(s.offers(TaxPeriodType.QUARTER))
        assertTrue(s.offers(TaxPeriodType.ANNUAL_NOTICE))
        assertFalse(s.offers(TaxPeriodType.ANNUAL_SETTLEMENT))
    }

    @Test
    fun `ngoai pham vi khong cho loai nao du may chu co tra danh sach`() {
        val s = scopeOf("OUT_OF_SCOPE", ScopeReason.FORCED_OVER_3B, listOf("QUARTER"))
        assertTrue(s.isOutOfScope)
        assertEquals(ScopeReason.FORCED_OVER_3B, s.reason)
        assertFalse(s.offers(TaxPeriodType.QUARTER))
    }

    @Test
    fun `trong pham vi chi cho loai may chu liet ke`() {
        val s = scopeOf("IN_SCOPE", null, listOf("QUARTER"))
        assertTrue(s.offers(TaxPeriodType.QUARTER))
        assertFalse(s.offers(TaxPeriodType.ANNUAL_NOTICE))
    }
}

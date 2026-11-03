package com.pos.tax.reconciliation.ui.feature.reconciliation.common

import com.pos.tax.reconciliation.core.util.VnDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconPeriodTest {

    private val today = VnDate(2026, 11, 3)

    @Test
    fun `mac dinh la Tat ca, khong gioi han`() {
        val f = PeriodFilter()
        assertTrue(f.isDefault)
        assertEquals(ReconPeriod.ALL, f.period)
        assertNull(f.fromIso(today))
        assertNull(f.toIso(today))
    }

    @Test
    fun `thang nay tu ngay 1 den hom nay`() {
        val f = PeriodFilter(ReconPeriod.THIS_MONTH)
        assertEquals("2026-11-01", f.fromIso(today))
        assertEquals("2026-11-03", f.toIso(today))
        assertFalse(f.isDefault)
    }

    @Test
    fun `30 ngay qua gom ca hom nay`() {
        val f = PeriodFilter(ReconPeriod.LAST_30_DAYS)
        assertEquals("2026-10-05", f.fromIso(today))
        assertEquals("2026-11-03", f.toIso(today))
        assertEquals(30L, VnDate.inclusiveDays(VnDate.parse(f.fromIso(today))!!, VnDate.parse(f.toIso(today))!!))
    }

    @Test
    fun `khoang tuy chon lay dung hai dau`() {
        val f = PeriodFilter(ReconPeriod.CUSTOM, VnDate(2026, 10, 1), VnDate(2026, 10, 31))
        assertEquals("2026-10-01", f.fromIso(today))
        assertEquals("2026-10-31", f.toIso(today))
    }

    @Test
    fun `ban nhap chon Tu sau Den thi Den tu bang Tu`() {
        val d = PeriodDraft(VnDate(2026, 10, 1), VnDate(2026, 10, 10)).withFrom(VnDate(2026, 10, 20))
        assertEquals(VnDate(2026, 10, 20), d.from)
        assertEquals(VnDate(2026, 10, 20), d.to)
        assertFalse(d.orderError)
        assertTrue(d.canApply)
    }

    @Test
    fun `chon Tu truoc Den thi giu Den`() {
        val d = PeriodDraft(VnDate(2026, 10, 15), VnDate(2026, 10, 20)).withFrom(VnDate(2026, 10, 1))
        assertEquals(VnDate(2026, 10, 20), d.to)
    }

    @Test
    fun `Den truoc Tu bao loi thu tu va Ap dung mo`() {
        val d = PeriodDraft(VnDate(2026, 10, 15), null).withTo(VnDate(2026, 10, 1))
        assertTrue(d.orderError)
        assertFalse(d.canApply)
    }

    @Test
    fun `thieu mot dau thi Ap dung mo`() {
        assertFalse(PeriodDraft(VnDate(2026, 10, 1), null).canApply)
        assertFalse(PeriodDraft(null, VnDate(2026, 10, 1)).canApply)
        assertTrue(PeriodDraft(VnDate(2026, 10, 1), VnDate(2026, 10, 1)).canApply)
    }
}

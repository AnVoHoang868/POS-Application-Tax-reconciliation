package com.pos.tax.reconciliation.domain.model.tax

import com.pos.tax.reconciliation.core.util.VnDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookPeriodRulesTest {

    @Test
    fun `quy hien tai tu dau quy den hom nay`() {
        assertEquals(VnDate(2026, 10, 1) to VnDate(2026, 11, 26), BookPeriodRules.currentQuarter(VnDate(2026, 11, 26)))
        assertEquals(VnDate(2026, 1, 1) to VnDate(2026, 3, 31), BookPeriodRules.currentQuarter(VnDate(2026, 3, 31)))
        assertEquals(VnDate(2026, 4, 1) to VnDate(2026, 4, 1), BookPeriodRules.currentQuarter(VnDate(2026, 4, 1)))
    }

    @Test
    fun `quy truoc la ca quy lich truoc, qua nam`() {
        assertEquals(VnDate(2026, 7, 1) to VnDate(2026, 9, 30), BookPeriodRules.previousQuarter(VnDate(2026, 11, 26)))
        assertEquals(VnDate(2025, 10, 1) to VnDate(2025, 12, 31), BookPeriodRules.previousQuarter(VnDate(2026, 2, 10)))
    }

    @Test
    fun `thang nay va nam nay`() {
        assertEquals(VnDate(2026, 11, 1) to VnDate(2026, 11, 26), BookPeriodRules.currentMonth(VnDate(2026, 11, 26)))
        assertEquals(VnDate(2026, 1, 1) to VnDate(2026, 11, 26), BookPeriodRules.currentYear(VnDate(2026, 11, 26)))
    }

    @Test
    fun `toi da 366 ngay tinh ca hai dau, khop may chu`() {
        val from = VnDate(2026, 1, 1)
        assertTrue(BookPeriodRules.isValid(from, from))
        // 2026-01-01 .. 2027-01-01 is 366 days inclusive.
        assertTrue(BookPeriodRules.isValid(from, from.plusDays(365)))
        assertFalse(BookPeriodRules.isValid(from, from.plusDays(366)))
        assertTrue(BookPeriodRules.isTooLong(from, from.plusDays(366)))
        // A leap year 01/01..31/12 is exactly 366 days and is allowed.
        assertTrue(BookPeriodRules.isValid(VnDate(2028, 1, 1), VnDate(2028, 12, 31)))
    }

    @Test
    fun `den ngay khong truoc tu ngay`() {
        val from = VnDate(2026, 5, 10)
        assertFalse(BookPeriodRules.isValid(from, from.plusDays(-1)))
        assertTrue(BookPeriodRules.isValid(from, from))
    }
}

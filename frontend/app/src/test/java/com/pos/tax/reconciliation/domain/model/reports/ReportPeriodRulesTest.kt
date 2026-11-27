package com.pos.tax.reconciliation.domain.model.reports

import com.pos.tax.reconciliation.core.util.VnDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Period chips, default bucket size and the 366-day limit. */
class ReportPeriodRulesTest {

    private val today = VnDate(2026, 11, 26)

    @Test
    fun `quick ranges by Vietnam today`() {
        assertEquals(ReportRange(today, today), ReportPeriodRules.quick(QuickRange.Today, today))
        assertEquals(ReportRange(VnDate(2026, 11, 20), today), ReportPeriodRules.quick(QuickRange.Last7Days, today))
        assertEquals(ReportRange(VnDate(2026, 11, 1), today), ReportPeriodRules.quick(QuickRange.ThisMonth, today))
        assertEquals(ReportRange(VnDate(2026, 10, 1), VnDate(2026, 10, 31)), ReportPeriodRules.quick(QuickRange.LastMonth, today))
    }

    @Test
    fun `last 7 days is seven days long and last month in January is December`() {
        assertEquals(7L, ReportPeriodRules.quick(QuickRange.Last7Days, today).days)
        val january = VnDate(2026, 1, 15)
        assertEquals(ReportRange(VnDate(2025, 12, 1), VnDate(2025, 12, 31)), ReportPeriodRules.quick(QuickRange.LastMonth, january))
    }

    @Test
    fun `a range matches its chip, anything else is custom`() {
        assertEquals(QuickRange.ThisMonth, ReportPeriodRules.matchQuick(ReportRange(VnDate(2026, 11, 1), today), today))
        assertEquals(QuickRange.LastMonth, ReportPeriodRules.matchQuick(ReportRange(VnDate(2026, 10, 1), VnDate(2026, 10, 31)), today))
        assertNull(ReportPeriodRules.matchQuick(ReportRange(VnDate(2026, 11, 2), today), today))
    }

    @Test
    fun `default group by follows the range length`() {
        fun groupOf(days: Long) = ReportPeriodRules.defaultGroupBy(ReportRange(today.plusDays(1 - days), today))
        assertEquals(RevenueGroupBy.DAY, groupOf(1))
        assertEquals(RevenueGroupBy.DAY, groupOf(31))
        assertEquals(RevenueGroupBy.WEEK, groupOf(32))
        assertEquals(RevenueGroupBy.WEEK, groupOf(120))
        assertEquals(RevenueGroupBy.MONTH, groupOf(121))
        assertEquals(RevenueGroupBy.MONTH, groupOf(366))
    }

    @Test
    fun `a range of 366 days is allowed and 367 is not`() {
        val start = VnDate(2026, 1, 1)
        assertEquals(365L, ReportRange(start, VnDate(2026, 12, 31)).days)
        assertFalse(ReportRange(start, VnDate(2027, 1, 1)).exceedsLimit)
        assertEquals(366L, ReportRange(start, VnDate(2027, 1, 1)).days)
        assertTrue(ReportRange(start, VnDate(2027, 1, 2)).exceedsLimit)
    }

    @Test
    fun `a range with the end before the start is not ordered`() {
        assertFalse(ReportRange(today, VnDate(2026, 11, 25)).isOrdered)
        assertTrue(ReportRange(today, today).isOrdered)
    }

    @Test
    fun `group by code round trip and unknown code means day`() {
        RevenueGroupBy.entries.forEach { assertEquals(it, RevenueGroupBy.fromCode(it.code)) }
        assertEquals(RevenueGroupBy.DAY, RevenueGroupBy.fromCode("quarter"))
        assertEquals(RevenueGroupBy.DAY, RevenueGroupBy.fromCode(null))
    }

    @Test
    fun `the previous range has the same length and ends the day before`() {
        val prev = ReportPeriodRules.previous(ReportRange(VnDate(2026, 11, 1), today))
        assertEquals(ReportRange(VnDate(2026, 10, 6), VnDate(2026, 10, 31)), prev)
        assertEquals(26L, prev.days)
        assertEquals(ReportRange(VnDate(2026, 11, 25), VnDate(2026, 11, 25)), ReportPeriodRules.previous(ReportRange(today, today)))
        assertEquals(ReportRange(VnDate(2026, 11, 13), VnDate(2026, 11, 19)), ReportPeriodRules.previous(ReportRange(VnDate(2026, 11, 20), today)))
    }

    @Test
    fun `percent change is rounded, signed and absent without a base`() {
        assertEquals(25, ReportPeriodRules.percentChange(1_000_000, 800_000))
        assertEquals(-50, ReportPeriodRules.percentChange(500, 1_000))
        assertEquals(0, ReportPeriodRules.percentChange(1_000, 1_000))
        assertEquals(33, ReportPeriodRules.percentChange(4, 3))
        assertEquals(-33, ReportPeriodRules.percentChange(2, 3))
        assertEquals(-100, ReportPeriodRules.percentChange(0, 700))
        assertNull(ReportPeriodRules.percentChange(500, 0))
        assertNull(ReportPeriodRules.percentChange(500, -10))
    }
}

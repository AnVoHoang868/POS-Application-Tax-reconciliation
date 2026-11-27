package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportRangeLabelTest {

    private val today = VnDate(2026, 11, 27)

    @Test
    fun `one day is today yesterday or a plain date and never a range`() {
        assertEquals(RangeLabel.Today("27/11/2026"), rangeLabel(ReportRange(today, today), today))
        val yesterday = today.plusDays(-1)
        assertEquals(RangeLabel.Yesterday("26/11/2026"), rangeLabel(ReportRange(yesterday, yesterday), today))
        val older = VnDate(2026, 11, 3)
        assertEquals(RangeLabel.Single("03/11/2026"), rangeLabel(ReportRange(older, older), today))
    }

    @Test
    fun `without a clock a single day is a plain date`() {
        assertEquals(RangeLabel.Single("27/11/2026"), rangeLabel(ReportRange(today, today)))
    }

    @Test
    fun `two days or more show the span with the year once`() {
        assertEquals(RangeLabel.Span("01/11", "27/11/2026"), rangeLabel(ReportRange(VnDate(2026, 11, 1), today), today))
        assertEquals(RangeLabel.Span("26/11", "27/11/2026"), rangeLabel(ReportRange(today.plusDays(-1), today), today))
    }

    @Test
    fun `a span across years keeps both full dates`() {
        assertEquals(
            RangeLabel.Span("15/12/2025", "10/01/2026"),
            rangeLabel(ReportRange(VnDate(2025, 12, 15), VnDate(2026, 1, 10)), today)
        )
    }
}

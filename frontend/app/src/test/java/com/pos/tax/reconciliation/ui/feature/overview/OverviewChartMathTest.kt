package com.pos.tax.reconciliation.ui.feature.overview

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.feature.reports.TEST_TODAY
import com.pos.tax.reconciliation.ui.feature.reports.profitLoss
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules behind the Overview charts: the sentence, previous-period line, waterfall, donut, cash numbers, picked period. */
class OverviewChartMathTest {

    // ---- revenue sentence

    @Test
    fun `an empty period gives the hint and never a percent`() {
        assertEquals(RevenueSentence.Empty, revenueSentence(0, 0, 500_000))
        assertEquals(RevenueSentence.Empty, revenueSentence(0, 0, null))
    }

    @Test
    fun `a period with revenue and a base to compare with gives the change`() {
        assertEquals(RevenueSentence.Change(1_180_000, 18), revenueSentence(4, 1_180_000, 1_000_000))
        assertEquals(RevenueSentence.Change(800_000, -20), revenueSentence(4, 800_000, 1_000_000))
        assertEquals(RevenueSentence.Change(1_000_000, 0), revenueSentence(4, 1_000_000, 1_000_000))
    }

    @Test
    fun `without a base or a previous report the sentence has no comparison`() {
        assertEquals(RevenueSentence.Plain(1_000_000), revenueSentence(2, 1_000_000, 0))
        assertEquals(RevenueSentence.Plain(1_000_000), revenueSentence(2, 1_000_000, null))
    }

    @Test
    fun `orders with zero net revenue still count as activity`() {
        assertEquals(RevenueSentence.Plain(0), revenueSentence(1, 0, 0))
    }

    // ---- previous period line

    @Test
    fun `previous values line up by position and missing ones stay null`() {
        assertEquals(listOf(10L, 20L, null), previousSeries(listOf(1, 2, 3), listOf(10, 20)))
        assertEquals(listOf(10L, 20L), previousSeries(listOf(1, 2), listOf(10, 20, 30)))
    }

    @Test
    fun `no line when there is no previous data or it is all zero`() {
        assertNull(previousSeries(listOf(1, 2), null))
        assertNull(previousSeries(listOf(1, 2), listOf(0, 0)))
        assertNull(previousSeries(listOf(1, 2), emptyList()))
    }

    // ---- empty axis

    @Test
    fun `an all-zero chart gets an axis ceiling and a chart with data does not`() {
        assertEquals(100_000L, axisFloor(listOf(0, 0, 0)))
        assertEquals(0L, axisFloor(listOf(0, 5)))
    }

    @Test
    fun `placeholder labels cover the first days of the range and stop at 31`() {
        val week = placeholderDayLabels(ReportRange(VnDate(2026, 11, 20), VnDate(2026, 11, 26)))
        assertEquals(listOf("20/11", "21/11", "22/11", "23/11", "24/11", "25/11", "26/11"), week)
        assertEquals(1, placeholderDayLabels(ReportRange(TEST_TODAY, TEST_TODAY)).size)
        assertEquals(31, placeholderDayLabels(ReportRange(VnDate(2026, 1, 1), VnDate(2026, 11, 26))).size)
    }

    // ---- waterfall

    @Test
    fun `waterfall of a profitable period runs revenue cost gross expense net`() {
        val bars = waterfall(profitLoss())
        assertEquals(
            listOf(WaterfallKind.Revenue, WaterfallKind.Cost, WaterfallKind.GrossProfit, WaterfallKind.Expense, WaterfallKind.NetProfit),
            bars.map { it.kind }
        )
        assertEquals(WaterfallBar(WaterfallKind.Revenue, 1_000_000, 0, 1_000_000), bars[0])
        assertEquals(WaterfallBar(WaterfallKind.Cost, -600_000, 1_000_000, 400_000), bars[1])
        assertEquals(WaterfallBar(WaterfallKind.GrossProfit, 400_000, 0, 400_000), bars[2])
        // Expense is gross minus net (operating 50k + fees 10k + shrinkage 5k = 65k).
        assertEquals(WaterfallBar(WaterfallKind.Expense, -65_000, 400_000, 335_000), bars[3])
        assertEquals(WaterfallBar(WaterfallKind.NetProfit, 335_000, 0, 335_000), bars[4])
        assertTrue(bars[1].isDeduction && bars[3].isDeduction && !bars[2].isDeduction)
        assertEquals(0L to 1_000_000L, waterfallSpan(bars))
    }

    @Test
    fun `a loss extends the axis below zero`() {
        val loss = ProfitLoss(500_000, 0, 500_000, 400_000, 100_000, 300_000, 0, 0, -200_000)
        val bars = waterfall(loss)
        assertEquals(WaterfallBar(WaterfallKind.Expense, -300_000, 100_000, -200_000), bars[3])
        assertEquals(WaterfallBar(WaterfallKind.NetProfit, -200_000, 0, -200_000), bars[4])
        assertEquals(-200_000L to 500_000L, waterfallSpan(bars))
    }

    @Test
    fun `profit split of a profitable period sums to one bar`() {
        val split = profitSplit(profitLoss())!!  // revenue 1,000,000, cost 600,000, expense 65,000, net 335,000
        assertEquals(0.6f, split.costShare, 0.0001f)
        assertEquals(0.065f, split.expenseShare, 0.0001f)
        assertEquals(0.335f, split.profitShare, 0.0001f)
        assertEquals(0f, split.overflowShare, 0f)
        assertEquals(34, split.marginPercent)  // 33.5 rounds up
    }

    @Test
    fun `profit split of a loss scales to the spend and marks the overflow`() {
        val loss = ProfitLoss(500_000, 0, 500_000, 400_000, 100_000, 300_000, 0, 0, -200_000)
        val split = profitSplit(loss)!!  // spent 700,000 against 500,000 of revenue
        assertEquals(400_000 / 700_000f, split.costShare, 0.0001f)
        assertEquals(100_000 / 700_000f, split.expenseShare, 0.0001f)
        assertEquals(0f, split.profitShare, 0f)
        assertEquals(200_000 / 700_000f, split.overflowShare, 0.0001f)
        assertEquals(1f, split.costShare + split.expenseShare + split.overflowShare, 0.0001f)
        assertEquals(-40, split.marginPercent)
    }

    @Test
    fun `profit split is null without net revenue`() {
        assertNull(profitSplit(ProfitLoss(0, 0, 0, 0, 0, 0, 0, 0, 0)))
    }

    @Test
    fun `axis fraction maps the value on the span and is flat for an empty axis`() {
        assertEquals(0.5f, axisFraction(0, -100, 100), 0.0001f)
        assertEquals(0f, axisFraction(-100, -100, 100), 0f)
        assertEquals(1f, axisFraction(100, -100, 100), 0f)
        assertEquals(0f, axisFraction(0, 0, 0), 0f)
    }

    @Test
    fun `verdict follows the sign of the net profit`() {
        assertEquals(ProfitVerdict.Profit, profitVerdict(1))
        assertEquals(ProfitVerdict.Loss, profitVerdict(-1))
        assertEquals(ProfitVerdict.Even, profitVerdict(0))
    }

    @Test
    fun `an all-zero profit report is an empty period`() {
        assertTrue(ProfitLoss(0, 0, 0, 0, 0, 0, 0, 0, 0).isEmptyPeriod())
        assertFalse(profitLoss().isEmptyPeriod())
    }

    // ---- donut

    @Test
    fun `donut with both sides has two arcs from 12 o'clock with a small gap`() {
        val arcs = donutArcs(paymentSplit(600_000, 300_000)!!)
        val cash = arcs.cash!!
        val transfer = arcs.transfer!!
        assertEquals(-90f + 1.5f, cash.start, 0.001f)
        assertEquals(240f - 3f, cash.sweep, 0.001f)
        assertEquals(-90f + 240f + 1.5f, transfer.start, 0.001f)
        assertEquals(120f - 3f, transfer.sweep, 0.001f)
        // Both arcs and both gaps fill the circle exactly.
        assertEquals(360f, cash.sweep + transfer.sweep + 6f, 0.001f)
    }

    @Test
    fun `donut with one side is a full ring`() {
        val onlyCash = donutArcs(paymentSplit(500, 0)!!)
        assertEquals(360f, onlyCash.cash!!.sweep, 0f)
        assertNull(onlyCash.transfer)
        val onlyTransfer = donutArcs(paymentSplit(0, 500)!!)
        assertNull(onlyTransfer.cash)
        assertEquals(360f, onlyTransfer.transfer!!.sweep, 0f)
    }

    // ---- cash numbers

    @Test
    fun `cash summary is received, what is taken off, and what is left`() {
        val s = overviewOf().cashSummary()
        assertEquals(CashSummary(received = 900_000, deducted = 0, net = 900_000), s)
        val withFees = overviewOf().copy(netReceived = 850_000).cashSummary()
        assertEquals(CashSummary(900_000, 50_000, 850_000), withFees)
    }

    @Test
    fun `cash summary never shows a negative deduction`() {
        assertEquals(0L, overviewOf().copy(netReceived = 1_000_000).cashSummary().deducted)
    }

    // ---- picked period

    @Test
    fun `a picked range equal to a chip gives that chip and any other is custom`() {
        assertEquals(PickedPeriod(QuickRange.Today, ReportRange(TEST_TODAY, TEST_TODAY)), pickPeriod(TEST_TODAY, TEST_TODAY, TEST_TODAY))
        val custom = ReportRange(TEST_TODAY.plusDays(-20), TEST_TODAY.plusDays(-10))
        assertEquals(PickedPeriod(null, custom), pickPeriod(custom.from, custom.to, TEST_TODAY))
    }

    @Test
    fun `last month matches no chip of the overview so it stays custom`() {
        val lastMonth = ReportRange(VnDate(2026, 10, 1), VnDate(2026, 10, 31))
        assertEquals(PickedPeriod(null, lastMonth), pickPeriod(lastMonth.from, lastMonth.to, TEST_TODAY))
    }

    @Test
    fun `a range that is future, unordered or longer than a year is refused`() {
        assertNull(pickPeriod(TEST_TODAY, TEST_TODAY.plusDays(1), TEST_TODAY))
        assertNull(pickPeriod(TEST_TODAY, TEST_TODAY.plusDays(-1), TEST_TODAY))
        assertNull(pickPeriod(TEST_TODAY.plusDays(-400), TEST_TODAY, TEST_TODAY))
    }

    @Test
    fun `short range drops the year inside one year and keeps it across years`() {
        assertEquals("05/11" to "12/11", shortRangeDates(ReportRange(VnDate(2026, 11, 5), VnDate(2026, 11, 12))))
        assertEquals("28/12/2025" to "03/01/2026", shortRangeDates(ReportRange(VnDate(2025, 12, 28), VnDate(2026, 1, 3))))
    }
}

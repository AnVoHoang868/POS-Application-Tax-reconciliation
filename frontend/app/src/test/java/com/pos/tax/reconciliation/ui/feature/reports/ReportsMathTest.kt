package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenuePoint
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportsMathTest {

    private fun product(quantity: String, revenue: Long, profit: Long? = null) =
        TopProduct("id", "name", null, BigDecimal(quantity), revenue, profit)

    @Test
    fun `shares are relative to the leader for each ranking`() {
        val items = listOf(product("10.000", 100_000, 40_000), product("5.000", 400_000, 10_000), product("0.000", 0, null))
        assertEquals(listOf(1f, 0.5f, 0f), rankShares(items, ProductRank.QUANTITY))
        assertEquals(listOf(0.25f, 1f, 0f), rankShares(items, ProductRank.REVENUE))
        assertEquals(listOf(1f, 0.25f, 0f), rankShares(items, ProductRank.PROFIT))
    }

    @Test
    fun `shares are all zero when nobody is above zero and empty for no items`() {
        assertEquals(listOf(0f, 0f), rankShares(listOf(product("1", 5, -10), product("2", 5, null)), ProductRank.PROFIT))
        assertEquals(emptyList<Float>(), rankShares(emptyList(), ProductRank.QUANTITY))
    }

    @Test
    fun `day labels come from yyyy-MM-dd and bad text gives an empty label`() {
        assertEquals("09/03", shortDayLabel("2026-03-09"))
        assertEquals("09/03/2026", fullDayLabel("2026-03-09"))
        assertEquals("", shortDayLabel("not a date"))
        assertEquals("", fullDayLabel(""))
    }

    @Test
    fun `axis label is month and year for months and the first day otherwise`() {
        val point = RevenuePoint("2026-03-01", "2026-03-31", "Tháng 3/2026", 0, 0, 0, 0)
        assertEquals("03/2026", bucketAxisLabel(point, RevenueGroupBy.MONTH))
        assertEquals("01/03", bucketAxisLabel(point, RevenueGroupBy.WEEK))
        assertEquals("01/03", bucketAxisLabel(point, RevenueGroupBy.DAY))
    }

    @Test
    fun `quantity drops trailing zeros and uses a decimal comma`() {
        assertEquals("12", formatQuantity(BigDecimal("12.000")))
        assertEquals("2,5", formatQuantity(BigDecimal("2.500")))
        assertEquals("0", formatQuantity(BigDecimal.ZERO))
        assertEquals("1.234,567", formatQuantity(BigDecimal("1234.567")))
    }

    @Test
    fun `a period with no order, refund or money is empty`() {
        assertEquals(true, emptyRevenueReport().hasNoActivity())
        assertEquals(false, revenueReport().hasNoActivity())
        assertEquals(false, revenueReport(net = 0, orders = 0, refund = 50_000).hasNoActivity())
        assertEquals(false, cashflowReport().hasNoActivity())
        assertEquals(true, cashflowReport().copy(totalReceived = 0, totalFees = 0, totalRefunded = 0).hasNoActivity())
        assertEquals(false, cashflowReport().copy(totalReceived = 0, totalFees = 0, totalRefunded = 9_000).hasNoActivity())
    }

    @Test
    fun `percent of the listed total uses the ranked metric and ignores negatives`() {
        val items = listOf(product("3.000", 100_000, 30_000), product("1.000", 300_000, -5_000), product("0.000", 0, null))
        assertEquals(listOf(75, 25, 0), rankPercents(items, ProductRank.QUANTITY))
        assertEquals(listOf(25, 75, 0), rankPercents(items, ProductRank.REVENUE))
        assertEquals(listOf(100, 0, 0), rankPercents(items, ProductRank.PROFIT))
        assertEquals(listOf(0, 0), rankPercents(listOf(product("0", 0), product("0", 0)), ProductRank.REVENUE))
        assertEquals(emptyList<Int>(), rankPercents(emptyList(), ProductRank.REVENUE))
    }

    @Test
    fun `percentOf rounds half up and clamps`() {
        assertEquals(33, percentOf(BigDecimal.ONE, BigDecimal(3)))
        assertEquals(67, percentOf(BigDecimal(2), BigDecimal(3)))
        assertEquals(0, percentOf(BigDecimal.ONE, BigDecimal.ZERO))
        assertEquals(100, percentOf(BigDecimal(5), BigDecimal(2)))
    }

    @Test
    fun `top five share of the stock needs five rows or the whole list`() {
        val values = listOf(500L, 300L, 100L, 50L, 30L, 20L)
        assertEquals(0.98f, topShareOfTotal(values, 1_000L, hasMore = true)!!, 0.0001f)
        assertEquals(1f, topShareOfTotal(listOf(60L, 40L), 100L, hasMore = false)!!, 0.0001f)
        assertNull(topShareOfTotal(listOf(60L, 40L), 1_000L, hasMore = true))
        assertNull(topShareOfTotal(values, 0L, hasMore = false))
        assertNull(topShareOfTotal(emptyList(), 100L, hasMore = false))
        assertEquals(1f, topShareOfTotal(values, 500L, hasMore = false)!!, 0.0001f)
    }

    @Test
    fun `value share is a bar length`() {
        assertEquals(0.25f, valueShare(25L, 100L), 0.0001f)
        assertEquals(0f, valueShare(0L, 100L), 0f)
        assertEquals(0f, valueShare(10L, 0L), 0f)
        assertEquals(25, sharePercent(0.25f))
    }
}

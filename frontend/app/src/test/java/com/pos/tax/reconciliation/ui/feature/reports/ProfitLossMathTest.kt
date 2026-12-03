package com.pos.tax.reconciliation.ui.feature.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfitLossMathTest {

    @Test
    fun `change against a positive previous period has amount and percent`() {
        assertEquals(ProfitChange(520_000, 18), profitChange(3_400_000, 2_880_000))
        assertEquals(ProfitChange(-500_000, -50), profitChange(500_000, 1_000_000))
    }

    @Test
    fun `change against a previous loss keeps only the amount`() {
        assertEquals(ProfitChange(700_000, null), profitChange(500_000, -200_000))
    }

    @Test
    fun `change is unknown while the previous period is not loaded`() {
        assertNull(profitChange(500_000, null))
    }

    @Test
    fun `percent of revenue needs revenue`() {
        assertEquals(40, percentOfRevenue(400_000, 1_000_000))
        assertEquals(-20, percentOfRevenue(-200_000, 1_000_000))
        assertNull(percentOfRevenue(100, 0))
    }

    @Test
    fun `revenue share is an empty bar for losses and no revenue`() {
        assertEquals(0.4f, revenueShare(400_000, 1_000_000), 0.0001f)
        assertEquals(0f, revenueShare(-5, 1_000_000), 0f)
        assertEquals(0f, revenueShare(5, 0), 0f)
        assertEquals(1f, revenueShare(2_000_000, 1_000_000), 0f)
    }
}

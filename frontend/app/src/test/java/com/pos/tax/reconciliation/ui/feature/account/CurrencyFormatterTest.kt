package com.pos.tax.reconciliation.ui.feature.account

import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class CurrencyFormatterTest {

    @Test
    fun `formatVnd with null should return 0 d`() {
        assertEquals("0 đ", CurrencyFormatter.formatVnd(null))
    }

    @Test
    fun `formatVnd with zero should return 0 d`() {
        assertEquals("0 đ", CurrencyFormatter.formatVnd(0L))
    }

    @Test
    fun `formatVnd with positive value formats with dot thousands separator`() {
        val result = CurrencyFormatter.formatVnd(15000000L)
        assertEquals("15.000.000 đ", result)
    }

    @Test
    fun `formatDiffVnd with positive value adds plus sign`() {
        val result = CurrencyFormatter.formatDiffVnd(50000L)
        assertEquals("+50.000 đ", result)
    }

    @Test
    fun `formatDiffVnd with negative value preserves minus sign`() {
        val result = CurrencyFormatter.formatDiffVnd(-30000L)
        assertEquals("-30.000 đ", result)
    }

    @Test
    fun `formatDiffVnd with zero does not add plus sign`() {
        val result = CurrencyFormatter.formatDiffVnd(0L)
        assertEquals("0 đ", result)
    }
}

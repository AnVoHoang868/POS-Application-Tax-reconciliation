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
    fun `formatMasked when isHidden is true should return masked dots`() {
        val result = CurrencyFormatter.formatMasked(15000000L, isHidden = true)
        assertEquals("•••••••• đ", result)
    }

    @Test
    fun `formatMasked when isHidden is false should return formatted vnd`() {
        val result = CurrencyFormatter.formatMasked(15000000L, isHidden = false)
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

    @Test
    fun `maskAccountNumber with null or blank should return empty string`() {
        assertEquals("", CurrencyFormatter.maskAccountNumber(null))
        assertEquals("", CurrencyFormatter.maskAccountNumber(""))
        assertEquals("", CurrencyFormatter.maskAccountNumber("   "))
    }

    @Test
    fun `maskAccountNumber with 4 digits or less should return plain string`() {
        assertEquals("1234", CurrencyFormatter.maskAccountNumber("1234"))
    }

    @Test
    fun `maskAccountNumber with more than 4 digits should mask all but last 4`() {
        assertEquals("•••• 7890", CurrencyFormatter.maskAccountNumber("1234567890"))
    }
}

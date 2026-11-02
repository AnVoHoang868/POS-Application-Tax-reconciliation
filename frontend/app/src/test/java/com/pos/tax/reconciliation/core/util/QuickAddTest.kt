package com.pos.tax.reconciliation.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAddTest {
    @Test
    fun `cong don tu rong`() = assertEquals("50000", MoneyInput.quickAdd("", 50_000))

    @Test
    fun `cong don nhieu lan`() {
        var v: String? = ""
        listOf(50_000L, 100_000L, 500_000L).forEach { v = MoneyInput.quickAdd(v!!, it) }
        assertEquals("650000", v)
    }

    @Test
    fun `vuot tran tra null`() {
        assertNull(MoneyInput.quickAdd(MoneyInput.MAX_AMOUNT.toString(), 50_000))
    }

    @Test
    fun `dung tran van hop le`() {
        assertEquals(MoneyInput.MAX_AMOUNT.toString(), MoneyInput.quickAdd((MoneyInput.MAX_AMOUNT - 50_000).toString(), 50_000))
    }
}

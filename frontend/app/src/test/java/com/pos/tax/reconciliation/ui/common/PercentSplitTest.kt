package com.pos.tax.reconciliation.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class PercentSplitTest {
    @Test
    fun `tong luon bang 100`() {
        val p = percentSplit(listOf(1L, 1L, 1L))
        assertEquals(100, p.sum())
    }

    @Test
    fun `thu 86 chi 14`() = assertEquals(listOf(86, 14), percentSplit(listOf(8_220_456L, 1_353_456L)))

    @Test
    fun `ca hai bang 0 thi 0 va 0`() = assertEquals(listOf(0, 0), percentSplit(listOf(0L, 0L)))

    @Test
    fun `mot ben bang 0`() = assertEquals(listOf(100, 0), percentSplit(listOf(500L, 0L)))
}

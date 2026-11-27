package com.pos.tax.reconciliation.ui.feature.reconciliation

import com.pos.tax.reconciliation.ui.common.ChipTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconMathTest {
    @Test
    fun allZeroGivesAllZeroFractions() {
        assertEquals(listOf(0f, 0f, 0f, 0f), statusSegmentFractions(listOf(0, 0, 0, 0)))
    }

    @Test
    fun fractionsFollowCountsAndSumToOne() {
        val f = statusSegmentFractions(listOf(5, 3, 1, 1))
        assertEquals(0.5f, f[0], 0.0001f)
        assertEquals(0.3f, f[1], 0.0001f)
        assertEquals(1f, f.sum(), 0.0001f)
    }

    @Test
    fun zeroCountStaysZeroAndSmallCountKeepsMinimum() {
        val f = statusSegmentFractions(listOf(1000, 0, 1, 0))
        assertEquals(0f, f[1], 0f)
        assertEquals(0f, f[3], 0f)
        assertTrue(f[2] >= RECON_MIN_SEGMENT_FRACTION * 0.9f)
        assertEquals(1f, f.sum(), 0.0001f)
    }

    @Test
    fun negativeCountsAreTreatedAsZero() {
        assertEquals(listOf(1f, 0f), statusSegmentFractions(listOf(4, -2)))
    }

    @Test
    fun waitToneByHours() {
        assertEquals(ChipTone.Neutral, unverifiedWaitTone(5))
        assertEquals(ChipTone.Warning, unverifiedWaitTone(24))
        assertEquals(ChipTone.Error, unverifiedWaitTone(72))
    }
}

package com.pos.tax.reconciliation.ui.feature.overview

import com.pos.tax.reconciliation.ui.feature.reports.topProduct
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure rules behind the Overview visuals: payment split, sparkline points, top product bars, attention severity. */
class OverviewVisualMathTest {

    @Test
    fun `payment split shares cash against the whole`() {
        val split = paymentSplit(600_000, 300_000)!!
        assertEquals(600_000L, split.cash)
        assertEquals(300_000L, split.transfer)
        assertEquals(2f / 3f, split.cashFraction, 0.0001f)
    }

    @Test
    fun `payment split with only one side fills the whole bar`() {
        assertEquals(1f, paymentSplit(500, 0)!!.cashFraction, 0f)
        assertEquals(0f, paymentSplit(0, 500)!!.cashFraction, 0f)
    }

    @Test
    fun `payment split hides when nothing was received`() {
        assertNull(paymentSplit(0, 0))
        assertNull(paymentSplit(-5, 0))
    }

    @Test
    fun `change percent is hidden for an empty period and shown otherwise`() {
        assertNull(visibleChangePercent(0, 500_000))
        assertEquals(25, visibleChangePercent(1_000_000, 800_000))
        assertNull(visibleChangePercent(1_000, 0))
    }

    @Test
    fun `top bars are relative to the first product`() {
        val items = listOf(
            topProduct("a").copy(revenue = 400_000),
            topProduct("b").copy(revenue = 100_000, quantity = BigDecimal("1")),
            topProduct("c").copy(revenue = 0)
        )
        assertEquals(listOf(1f, 0.25f, 0f), topShares(items))
    }

    @Test
    fun `top bars are empty for no products or a first revenue that is not positive`() {
        assertEquals(emptyList<Float>(), topShares(emptyList()))
        assertEquals(listOf(0f), topShares(listOf(topProduct("a").copy(revenue = 0))))
    }

    @Test
    fun `attention severity follows the kind`() {
        assertEquals(AttentionSeverity.Error, AttentionKind.FailedEinvoice.severity())
        assertEquals(AttentionSeverity.Error, AttentionKind.OverdueDebt.severity())
        assertEquals(AttentionSeverity.Warning, AttentionKind.NearExpiry.severity())
        assertEquals(AttentionSeverity.Warning, AttentionKind.LowStock.severity())
        assertEquals(AttentionSeverity.Warning, AttentionKind.PendingInvoices.severity())
        assertEquals(AttentionSeverity.Warning, AttentionKind.Unreconciled.severity())
    }
}

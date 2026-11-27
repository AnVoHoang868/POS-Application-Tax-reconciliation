package com.pos.tax.reconciliation.ui.feature.overview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules of the Overview: the change against the last period and the "needs attention" rows. */
class OverviewMathTest {

    @Test
    fun `no percent when the previous period is zero or negative`() {
        assertNull(changePercent(500_000, 0))
        assertNull(changePercent(500_000, -100))
        assertNull(changePercent(0, 0))
    }

    @Test
    fun `increase and decrease in whole percent`() {
        assertEquals(25, changePercent(1_000_000, 800_000))
        assertEquals(-50, changePercent(500_000, 1_000_000))
        assertEquals(0, changePercent(1_000, 1_000))
        assertEquals(-100, changePercent(0, 1_000))
    }

    @Test
    fun `percent is rounded half up`() {
        assertEquals(33, changePercent(1_333, 1_000)) // 33.3
        assertEquals(34, changePercent(1_335, 1_000)) // 33.5 -> 34
        assertEquals(-33, changePercent(667, 1_000)) // -33.3
    }

    @Test
    fun `no row when every counter is zero`() {
        assertTrue(overviewOf().attentionItems(FULL_ACCESS).isEmpty())
    }

    @Test
    fun `only counters above zero give a row and the order is fixed`() {
        val items = overviewOf(pending = 2, lowStock = 5, debtOverdue = 1, debtTotal = 700_000).attentionItems(FULL_ACCESS)
        assertEquals(listOf(AttentionKind.PendingInvoices, AttentionKind.LowStock, AttentionKind.OverdueDebt), items.map { it.kind })
        assertEquals(listOf(2, 5, 1), items.map { it.count })
        assertEquals(700_000L, items.last().amount)
        assertNull(items.first().amount)
    }

    @Test
    fun `rows lead to their targets`() {
        val items = overviewOf(
            pending = 1, unmatched = 1, failedEinvoice = 1, lowStock = 1, nearExpiry = 1, debtOverdue = 1
        ).attentionItems(FULL_ACCESS)
        assertEquals(
            listOf(
                OverviewTarget.PendingInvoices, OverviewTarget.Reconciliation, OverviewTarget.FailedEinvoices,
                OverviewTarget.Products, OverviewTarget.Products, OverviewTarget.SupplierDebts
            ),
            items.map { it.target }
        )
    }

    @Test
    fun `a row without the matching permission is shown but has no target`() {
        val access = FULL_ACCESS.copy(canReconcile = false, canViewTax = false, canViewDebt = false)
        val items = overviewOf(unmatched = 1, failedEinvoice = 1, debtOverdue = 1).attentionItems(access)
        assertEquals(3, items.size)
        assertTrue(items.all { it.target == null })
    }

    @Test
    fun `an empty period is detected only when every figure is zero`() {
        assertTrue(overviewOf(revenue = 0, orders = 0).copy(netReceived = 0, expenseTotal = 0).hasNoActivity())
        assertFalse(overviewOf(revenue = 0, orders = 0).hasNoActivity())
        assertFalse(overviewOf().hasNoActivity())
    }
}

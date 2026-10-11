package com.pos.tax.reconciliation.ui.feature.products

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProductFormatTest {

    @Test
    fun `parseQuantity chap nhan dau phay va cham`() {
        assertEquals(2.5, parseQuantity("2,5")!!, 0.0)
        assertEquals(2.5, parseQuantity("2.5")!!, 0.0)
        assertEquals(0.0, parseQuantity("0")!!, 0.0)
    }

    @Test
    fun `parseQuantity tu choi rong chu va so am`() {
        assertNull(parseQuantity(""))
        assertNull(parseQuantity("  "))
        assertNull(parseQuantity("abc"))
        assertNull(parseQuantity("-1"))
    }

    @Test
    fun `formatQuantity bo phan thap phan thua`() {
        assertEquals("3", formatQuantity(3.0))
        assertEquals("2,5", formatQuantity(2.5))
        assertEquals("0,125", formatQuantity(0.125))
    }

    @Test
    fun `nhom thue khop bang tax_categories cua may chu`() {
        assertEquals(
            listOf("DISTRIBUTION_GOODS", "SERVICES_CONSTRUCTION", "MANUFACTURING_TRANSPORT", "OTHER_ACTIVITIES"),
            TaxGroups.map { it.code }
        )
    }
}

package com.pos.tax.reconciliation.ui.feature.imports.components

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportFormattersTest {

    @Test
    fun `formatImportDateOnly doi yyyy-MM-dd sang dd-MM-yyyy`() {
        assertEquals("30/10/2026", formatImportDateOnly("2026-10-30"))
        assertEquals("30/10/2026", formatImportDateOnly("2026-10-30T00:00:00"))
    }

    @Test
    fun `formatImportDateOnly tra rong khi khong phai ngay`() {
        assertEquals("", formatImportDateOnly(null))
        assertEquals("", formatImportDateOnly(""))
        assertEquals("", formatImportDateOnly("abc"))
    }

    @Test
    fun `formatImportQuantity gon so nguyen va dung dau phay`() {
        assertEquals("20", formatImportQuantity(20.0))
        assertEquals("1,5", formatImportQuantity(1.5))
        assertEquals("0,125", formatImportQuantity(0.125))
    }
}

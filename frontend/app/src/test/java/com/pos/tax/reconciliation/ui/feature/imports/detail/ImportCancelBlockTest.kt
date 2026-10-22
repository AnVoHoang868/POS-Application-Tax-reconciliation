package com.pos.tax.reconciliation.ui.feature.imports.detail

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportCancelBlockTest {

    @Test
    fun `fromCode nhan dien cac ly do cua may chu`() {
        assertEquals(ImportCancelBlock.DEBT_PAID, ImportCancelBlock.fromCode("DEBT_PAID"))
        assertEquals(ImportCancelBlock.STOCK_CONSUMED, ImportCancelBlock.fromCode("STOCK_CONSUMED"))
        assertEquals(ImportCancelBlock.ACCOUNT_CLOSED, ImportCancelBlock.fromCode("ACCOUNT_CLOSED"))
        assertEquals(ImportCancelBlock.TRACK_EXPIRY_CHANGED, ImportCancelBlock.fromCode("TRACK_EXPIRY_CHANGED"))
    }

    @Test
    fun `fromCode khong phan biet hoa thuong`() {
        assertEquals(ImportCancelBlock.DEBT_PAID, ImportCancelBlock.fromCode("debt_paid"))
    }

    @Test
    fun `fromCode ma la hoac null thi la OTHER`() {
        assertEquals(ImportCancelBlock.OTHER, ImportCancelBlock.fromCode(null))
        assertEquals(ImportCancelBlock.OTHER, ImportCancelBlock.fromCode(""))
        assertEquals(ImportCancelBlock.OTHER, ImportCancelBlock.fromCode("XYZ"))
    }
}

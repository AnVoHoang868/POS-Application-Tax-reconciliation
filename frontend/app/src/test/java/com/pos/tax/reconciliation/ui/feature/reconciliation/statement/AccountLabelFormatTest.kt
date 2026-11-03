package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountLabelFormatTest {

    private val masked = "%1\$s · ******%2\$s"
    private val last4Only = "******%1\$s"

    @Test
    fun `nhan day du chi co ten mot lan`() {
        assertEquals("QA-M10 MB · ******3445", AccountLabelFormat.label("QA-M10 MB", "3445", masked))
    }

    @Test
    fun `khong co 4 so cuoi thi chi hien ten`() {
        assertEquals("QA-M10 MB", AccountLabelFormat.label("QA-M10 MB", null, masked))
        assertEquals("QA-M10 MB", AccountLabelFormat.label("QA-M10 MB", " ", masked))
    }

    @Test
    fun `dong phu khong lap ten tai khoan khi khong co ngan hang`() {
        assertEquals("******3445", AccountLabelFormat.secondary("QA-M10 MB", null, "3445", masked, last4Only))
    }

    @Test
    fun `dong phu khong lap ten khi ngan hang trung ten tai khoan`() {
        assertEquals("******3445", AccountLabelFormat.secondary("QA-M10 MB", "QA-M10 MB", "3445", masked, last4Only))
    }

    @Test
    fun `dong phu co ngan hang khac ten thi hien ngan hang va 4 so`() {
        assertEquals("MB Bank · ******3445", AccountLabelFormat.secondary("Quy MB", "MB Bank", "3445", masked, last4Only))
    }

    @Test
    fun `dong phu thieu 4 so cuoi`() {
        assertEquals("MB Bank", AccountLabelFormat.secondary("Quy MB", "MB Bank", null, masked, last4Only))
        assertNull(AccountLabelFormat.secondary("Quy MB", null, null, masked, last4Only))
        assertNull(AccountLabelFormat.secondary("Quy MB", "Quy MB", null, masked, last4Only))
    }
}

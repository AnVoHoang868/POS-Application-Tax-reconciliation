package com.pos.tax.reconciliation.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ToastVisualsTest {
    @Test
    fun `toast co mo ta day du cho nut Xem phieu`() {
        val v = ToastVisuals("Đã ghi phiếu PC000212", "Xem", "Xem phiếu PC000212")
        assertEquals("Xem", v.actionLabel)
        assertEquals("Xem phiếu PC000212", v.actionDescription)
        assertFalse(v.withDismissAction)
    }
}

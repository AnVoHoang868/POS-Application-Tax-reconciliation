package com.pos.tax.reconciliation.ui.feature.returns

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.returns.RefundMethod
import com.pos.tax.reconciliation.domain.model.returns.ReturnableLine
import com.pos.tax.reconciliation.ui.feature.returns.create.ReturnLineDraft
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA M8: giá trị biên số lượng trả và ước tính tiền hoàn (BR-RET-01/02); khớp tài khoản theo hình thức hoàn. */
class ReturnLineDraftTest {

    private fun draft(qty: String = "3", returnable: String = "3", amount: Long = 29_999L, input: String = qty, selected: Boolean = true) =
        ReturnLineDraft(
            line = ReturnableLine(
                "d", InvoiceLineType.NORMAL, null, "p", "SP", "SKU", null, BigDecimal(qty), BigDecimal.ZERO,
                BigDecimal(returnable), amount, null
            ),
            children = emptyList(), selected = selected, quantityInput = input
        )

    @Test
    fun `bien so luong 0, 0 phay 001, bang con tra duoc, lon hon mot don vi nho nhat`() {
        assertEquals(R.string.returns_err_qty_invalid, draft(input = "0").quantityErrorRes)
        assertEquals(R.string.returns_err_qty_invalid, draft(input = "").quantityErrorRes)
        assertEquals(R.string.returns_err_qty_invalid, draft(input = "abc").quantityErrorRes)
        assertNull(draft(input = "0.001").quantityErrorRes)
        assertNull(draft(input = "3").quantityErrorRes)
        assertNull(draft(input = "3.000").quantityErrorRes)
        assertEquals(R.string.returns_err_qty_over, draft(input = "3.001").quantityErrorRes)
    }

    @Test
    fun `dong chua chon luon hop le, khong tinh tien`() {
        val d = draft(input = "99", selected = false)
        assertTrue(d.isValid)
        assertNull(d.quantityErrorRes)
        assertEquals(0L, d.estimateAmount)
    }

    @Test
    fun `uoc tinh tien hoan lam tron HALF_UP theo thanh tien dong sau giam`() {
        assertEquals(10_000L, draft(input = "1").estimateAmount)        // 29999/3 = 9999,67
        assertEquals(19_999L, draft(input = "2").estimateAmount)        // 19999,33
        assertEquals(29_999L, draft(input = "3").estimateAmount)
        assertEquals(100L, draft(qty = "5", returnable = "5", amount = 500_000L, input = "0.001").estimateAmount)
        assertEquals(0L, draft(input = "4").estimateAmount)             // vuot: khong hop le thi 0
    }

    @Test
    fun `dong goc co so luong 0 khong chia cho 0`() {
        val d = draft(qty = "0", returnable = "1", input = "1")
        assertEquals(0L, d.estimateAmount)
    }

    @Test
    fun `tai khoan hop le theo hinh thuc hoan (khop may chu)`() {
        assertTrue(RefundMethod.CASH.acceptsAccountType("CASH"))
        assertFalse(RefundMethod.CASH.acceptsAccountType("BANK"))
        assertFalse(RefundMethod.CASH.acceptsAccountType("E_WALLET"))
        assertTrue(RefundMethod.BANK_TRANSFER.acceptsAccountType("BANK"))
        assertTrue(RefundMethod.BANK_TRANSFER.acceptsAccountType("E_WALLET"))
        assertFalse(RefundMethod.BANK_TRANSFER.acceptsAccountType("CASH"))
    }

    @Test
    fun `dong chon duoc - khong phai con combo va con so luong tra`() {
        fun l(t: InvoiceLineType, r: String) = ReturnableLine("x", t, null, "p", "n", "s", null, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal(r), 1, null)
        assertTrue(l(InvoiceLineType.NORMAL, "1").isSelectable)
        assertTrue(l(InvoiceLineType.COMBO_PARENT, "1").isSelectable)
        assertFalse(l(InvoiceLineType.COMBO_CHILD, "1").isSelectable)
        assertFalse(l(InvoiceLineType.NORMAL, "0").isSelectable)
    }
}

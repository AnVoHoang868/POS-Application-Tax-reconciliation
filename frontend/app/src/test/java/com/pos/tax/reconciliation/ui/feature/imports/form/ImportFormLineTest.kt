package com.pos.tax.reconciliation.ui.feature.imports.form

import com.pos.tax.reconciliation.domain.model.importreceipt.CreateImportReceiptParams
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportLineParams
import com.pos.tax.reconciliation.ui.feature.products.sampleProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportFormLineTest {

    private fun line(
        qty: Double = 1.0,
        price: Long = 0L,
        track: Boolean = false,
        batch: String? = null,
        expiry: String? = null
    ) = ImportFormLine("k1", "p1", "Sữa", "SP-p1", track, qty, price, batch, expiry)

    @Test
    fun `thanh tien lam tron ve dong`() {
        assertEquals(15_000L, line(qty = 1.5, price = 10_000).amount)
        assertEquals(3L, line(qty = 0.333, price = 10).amount)
        assertEquals(2L, line(qty = 0.5, price = 3).amount)
    }

    @Test
    fun `hang khong theo doi han dung thi bo so lo va han dung khi gui`() {
        val p = line(batch = "L1", expiry = "2027-01-01").toParams()
        assertNull(p.batchCode)
        assertNull(p.expiryDate)
    }

    @Test
    fun `hang theo doi han dung thi giu so lo va han dung`() {
        val p = line(track = true, batch = "L1", expiry = "2027-01-01").toParams()
        assertEquals("L1", p.batchCode)
        assertEquals("2027-01-01", p.expiryDate)
    }

    @Test
    fun `fromProduct lay thong tin tu san pham voi so luong 1 va gia 0`() {
        val product = sampleProduct(id = "x9", name = "Bút").copy(trackExpiry = true)
        val l = ImportFormLine.fromProduct("line-1", product)
        assertEquals("line-1", l.key)
        assertEquals("x9", l.productId)
        assertEquals("Bút", l.productName)
        assertEquals(true, l.trackExpiry)
        assertEquals(1.0, l.quantity, 0.0)
        assertEquals(0L, l.unitPrice)
    }

    @Test
    fun `tong tien va con no cua phieu`() {
        val params = CreateImportReceiptParams(
            id = "i", supplierId = "sup-1", importTime = null,
            lines = listOf(ImportLineParams("a", 2.0, 50_000), ImportLineParams("b", 1.0, 20_000)),
            paidAmount = 100_000, accountId = "acc", dueDate = null, note = null
        )
        assertEquals(120_000L, params.totalAmount)
        assertEquals(20_000L, params.debtAmount)
    }
}

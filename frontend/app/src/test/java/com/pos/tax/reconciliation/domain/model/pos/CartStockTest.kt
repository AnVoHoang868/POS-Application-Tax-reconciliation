package com.pos.tax.reconciliation.domain.model.pos

import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.model.product.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** So giỏ hàng với tồn bán được của máy chủ: chặn sớm trước khi chốt đơn (nhận xét kiểm thử M5, 2026-12-15). */
class CartStockTest {

    private fun product(id: String, warranty: Boolean = false) = CatalogProduct(
        id = id, sku = "SKU-$id", barcode = null, name = "Hàng $id", unit = "cái", productType = ProductType.GOODS,
        sellingPrice = 10_000, trackWarranty = warranty, warrantyDays = 0, trackExpiry = false, imageUrl = null
    )

    private fun level(id: String, sellable: String?) = id to StockLevel(id, sellable?.let(::BigDecimal))

    private val milk = product("milk")
    private val phone = product("phone", warranty = true)

    @Test
    fun `lines of the same product are added up, serial units included`() {
        val items = listOf(
            CartItem("l1", milk, 2.0), CartItem("l2", phone, 1.0, serial = "A"), CartItem("l3", phone, 1.0, serial = "B")
        )
        val requested = CartStock.requested(items)
        assertEquals(0, BigDecimal("2").compareTo(requested.getValue("milk")))
        assertEquals(0, BigDecimal("2").compareTo(requested.getValue("phone")))
    }

    @Test
    fun `only products above their sellable stock are short`() {
        val items = listOf(CartItem("l1", milk, 3.0), CartItem("l2", phone, 1.0, serial = "A"))
        val shortages = CartStock.shortages(items, mapOf(level("milk", "2.000"), level("phone", "5.000")))
        assertEquals(listOf("milk"), shortages.map { it.product.id })
        assertEquals(0, BigDecimal("2").compareTo(shortages.single().available))
    }

    @Test
    fun `unknown stock and unlimited services are never short`() {
        val items = listOf(CartItem("l1", milk, 100.0), CartItem("l2", phone, 1.0, serial = "A"))
        assertTrue(CartStock.shortages(items, mapOf(level("phone", null))).isEmpty())
    }

    @Test
    fun `adding one more is refused only when it would go past the stock`() {
        val items = listOf(CartItem("l1", milk, 2.0))
        assertNull(CartStock.shortageIfAdded(items, milk, BigDecimal.ONE, StockLevel("milk", BigDecimal("3.000"))))
        val short = CartStock.shortageIfAdded(items, milk, BigDecimal.ONE, StockLevel("milk", BigDecimal("2.000")))
        assertEquals(0, BigDecimal("3").compareTo(short!!.requested))
        assertTrue(CartStock.shortageIfAdded(emptyList(), milk, BigDecimal.ONE, StockLevel("milk", BigDecimal.ZERO)) != null)
        assertNull(CartStock.shortageIfAdded(items, milk, BigDecimal.ONE, null))
    }

    @Test
    fun `sold out means zero or less, unlimited is not sold out`() {
        assertTrue(StockLevel("milk", BigDecimal("0.000")).isOut)
        assertTrue(!StockLevel("milk", BigDecimal("0.500")).isOut)
        assertTrue(!StockLevel("svc", null).isOut)
    }
}

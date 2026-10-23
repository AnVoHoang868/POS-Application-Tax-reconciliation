package com.pos.tax.reconciliation.domain.model.pos

import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PosDomainTest {

    private fun product(id: String, price: Long, warranty: Boolean = false) = CatalogProduct(
        id = id, sku = "SKU-$id", barcode = null, name = "SP $id", unit = "cái", productType = ProductType.GOODS,
        sellingPrice = price, trackWarranty = warranty, warrantyDays = if (warranty) 365 else 0,
        trackExpiry = false, imageUrl = null
    )

    private var counter = 0
    private val newId = { "line-${counter++}" }

    // ---- CartOps

    @Test fun `them cung san pham thi cong don so luong`() {
        val p = product("a", 10_000)
        val items = CartOps.addProduct(CartOps.addProduct(emptyList(), p, 1.0, newId), p, 2.0, newId)
        assertEquals(1, items.size)
        assertEquals(3.0, items[0].quantity, 0.0)
    }

    @Test fun `hang bao hanh moi don vi mot dong`() {
        val p = product("w", 5_000_000, warranty = true)
        val items = CartOps.addSerialUnit(CartOps.addSerialUnit(emptyList(), p, " IMEI1 ", newId), p, "IMEI2", newId)
        assertEquals(2, items.size)
        assertEquals("IMEI1", items[0].serial)
        assertTrue(CartOps.hasSerial(items, "w", "imei2"))
        assertFalse(CartOps.hasSerial(items, "w", "IMEI3"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hang bao hanh khong the them khong serial`() {
        CartOps.addProduct(emptyList(), product("w", 1, warranty = true), 1.0, newId)
    }

    @Test fun `so luong nho hon hoac bang 0 thi xoa dong`() {
        val items = CartOps.addProduct(emptyList(), product("a", 1_000), 1.0, newId)
        assertTrue(CartOps.setQuantity(items, items[0].lineId, 0.0).isEmpty())
    }

    @Test fun `khong doi so luong dong co serial`() {
        val items = CartOps.addSerialUnit(emptyList(), product("w", 1_000, warranty = true), "S", newId)
        assertEquals(1.0, CartOps.setQuantity(items, items[0].lineId, 5.0)[0].quantity, 0.0)
    }

    @Test fun `doi gia dung gia moi khi tinh tien`() {
        val items = CartOps.addProduct(emptyList(), product("a", 10_000), 2.0, newId)
        val changed = CartOps.setPriceOverride(items, items[0].lineId, PriceOverride(8_000, "khách quen"))
        assertEquals(16_000L, changed[0].estimatedAmount)
    }

    @Test fun `lam tron so luong thap phan`() {
        val items = CartOps.addProduct(emptyList(), product("a", 10_001), 0.5, newId)
        assertEquals(5_001L, items[0].estimatedAmount)
    }

    // ---- CartCalculator

    @Test fun `thu tu giam gia va chan khong am`() {
        val items = CartOps.addProduct(emptyList(), product("a", 100_000), 1.0, newId)
        val e = CartCalculator.estimate(items, voucherDiscount = 70_000, manualDiscount = 50_000, loyaltyDiscount = 50_000)
        assertEquals(70_000L, e.voucherDiscount)
        assertEquals(30_000L, e.manualDiscount)
        assertEquals(0L, e.loyaltyDiscount)
        assertEquals(0L, e.payable)
    }

    @Test fun `diem doi khong vuot so tien con phai tra`() {
        val cfg = LoyaltyConfig(earnPerAmount = 10_000, redeemValue = 1_000)
        assertEquals(50, CartCalculator.maxRedeemablePoints(customerPoints = 500, config = cfg, payableBeforeLoyalty = 50_500))
        assertEquals(20, CartCalculator.maxRedeemablePoints(20, cfg, 50_500))
        assertEquals(0, CartCalculator.maxRedeemablePoints(20, LoyaltyConfig.Disabled, 50_500))
        assertEquals(5_000L, CartCalculator.loyaltyDiscount(5, cfg))
    }

    // ---- PaymentPlanner

    private fun cash(amount: Long, tendered: Long? = null) =
        PaymentDraft("p", PaymentMethod.CASH, "acc", amount, tendered)

    @Test fun `thanh toan du 100 phan tram`() {
        assertTrue(PaymentPlanner.isComplete(100_000, listOf(cash(100_000))))
        assertFalse(PaymentPlanner.isComplete(100_000, listOf(cash(60_000))))
        assertFalse(PaymentPlanner.isComplete(100_000, listOf(cash(120_000))))
        assertEquals(40_000L, PaymentPlanner.remaining(100_000, listOf(cash(60_000))))
    }

    @Test fun `khong co dong nao la khong hop le khi can tra tien`() {
        assertFalse(PaymentPlanner.isComplete(100_000, emptyList()))
        assertTrue(PaymentPlanner.isComplete(0, emptyList()))
    }

    @Test fun `phai chon tai khoan nhan tien`() {
        assertFalse(PaymentPlanner.isComplete(100, listOf(PaymentDraft("p", PaymentMethod.CASH, null, 100))))
    }

    @Test fun `tien khach dua phai khong nho hon so tien`() {
        assertFalse(PaymentPlanner.isComplete(100_000, listOf(cash(100_000, 90_000))))
        assertTrue(PaymentPlanner.isComplete(100_000, listOf(cash(100_000, 200_000))))
        assertEquals(100_000L, cash(100_000, 200_000).change)
    }

    @Test fun `chuyen khoan thi hoa don cho thanh toan`() {
        val transfer = PaymentDraft("t", PaymentMethod.VIETQR, "acc", 50_000)
        assertTrue(PaymentPlanner.willBePending(listOf(cash(50_000), transfer)))
        assertFalse(PaymentPlanner.willBePending(listOf(cash(50_000))))
    }

    @Test fun `tien khach dua chi gui cho tien mat`() {
        val params = PaymentPlanner.toParams(
            listOf(cash(10_000, 20_000), PaymentDraft("c", PaymentMethod.CARD, "acc", 5_000, 9_000))
        )
        assertEquals(20_000L, params[0].tenderedAmount)
        assertEquals(null, params[1].tenderedAmount)
    }

    @Test fun `goi y tien khach dua`() {
        assertEquals(listOf(95_000L, 100_000L, 200_000L, 500_000L), PaymentPlanner.cashSuggestions(95_000))
        assertTrue(PaymentPlanner.cashSuggestions(0).isEmpty())
    }
}

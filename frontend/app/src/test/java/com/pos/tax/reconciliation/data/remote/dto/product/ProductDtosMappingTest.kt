package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductDtosMappingTest {

    private val resolve: (String) -> String = { "https://host" + it }

    @Test
    fun `ProductDto map day du va ghep dia chi anh`() {
        val dto = ProductDto(
            id = "p1", sku = "SP1", barcode = "893", name = "Chuột", unit = "cái",
            productType = "GOODS", sellingPrice = 150_000, stockQuantity = 2.5, minStockAlert = 3.0,
            taxCategoryCode = "DISTRIBUTION_GOODS", trackWarranty = true, warrantyDays = 12,
            images = listOf(ProductImageDto("i1", "/media/a.webp", isPrimary = true)),
            purchasePrice = 90_000, averageCost = 95_000
        )
        val p = dto.toDomain(resolve)
        assertEquals(ProductType.GOODS, p.productType)
        assertEquals(2.5, p.stockQuantity, 0.0)
        assertEquals("https://host/media/a.webp", p.primaryImageUrl)
        assertEquals(90_000L, p.purchasePrice)
        assertTrue(p.isLowStock)
    }

    @Test
    fun `nguoi khong co quyen khong nhan gia nhap va gia von`() {
        val p = ProductDto(id = "p1", name = "A").toDomain(resolve)
        assertNull(p.purchasePrice)
        assertNull(p.averageCost)
    }

    @Test
    fun `gia tri enum la thi mac dinh an toan`() {
        val p = ProductDto(id = "p1", name = "A", productType = "???", businessStatus = "???").toDomain(resolve)
        assertEquals(ProductType.GOODS, p.productType)
        assertEquals(BusinessStatus.ON_SALE, p.businessStatus)
    }

    @Test
    fun `sellableQuantity theo loai san pham`() {
        val goods = ProductDto(id = "g", name = "G", stockQuantity = 4.0).toDomain(resolve)
        val combo = ProductDto(id = "c", name = "C", productType = "COMBO", availableQuantity = 2.0).toDomain(resolve)
        val service = ProductDto(id = "s", name = "S", productType = "SERVICE", isInventoryTracked = false).toDomain(resolve)
        assertEquals(4.0, goods.sellableQuantity!!, 0.0)
        assertEquals(2.0, combo.sellableQuantity!!, 0.0)
        assertNull(service.sellableQuantity)
        assertFalse(service.isLowStock)
    }

    @Test
    fun `CategoryDto xac dinh trang thai hoat dong`() {
        assertTrue(CategoryDto("1", "A", status = "ACTIVE").toDomain().isActive)
        assertFalse(CategoryDto("1", "A", status = "INACTIVE").toDomain().isActive)
    }

    @Test
    fun `anh vua tai len dung image_id`() {
        val img = ProductImageUploadedDto("img9", "/media/x.webp", true).toDomain(resolve)
        assertEquals("img9", img.id)
        assertEquals("https://host/media/x.webp", img.url)
    }

    @Test
    fun `thanh phan combo map dung`() {
        val c = ComboComponentDto("p2", "SP2", "Phím", "GOODS", 2.0).toDomain { it }
        assertEquals(2.0, c.quantity, 0.0)
        assertEquals(ProductType.GOODS, c.productType)
    }
}

package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductPatchBodyTest {

    private val mapAdapter = Moshi.Builder().build()
        .adapter<Map<String, Any?>>(Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java))

    private fun parse(form: ProductForm): Map<String, Any?> {
        val body = ProductPatchBody.fromForm(form)
        val buffer = Buffer()
        body.writeTo(buffer)
        return mapAdapter.fromJson(buffer.readUtf8())!!
    }

    private fun form(barcode: String? = null, categoryId: String? = null, sku: String? = null) = ProductForm(
        name = "Chuột",
        sku = sku,
        barcode = barcode,
        categoryId = categoryId,
        sellingPrice = 150_000,
        purchasePrice = 90_000,
        taxCategoryCode = "DISTRIBUTION_GOODS",
        businessStatus = BusinessStatus.STOP_SELLING
    )

    @Test
    fun `barcode va category null duoc gui tuong minh de xoa`() {
        val json = parse(form(barcode = null, categoryId = null))
        assertTrue(json.containsKey("barcode"))
        assertNull(json["barcode"])
        assertTrue(json.containsKey("category_id"))
        assertNull(json["category_id"])
    }

    @Test
    fun `barcode va category co gia tri duoc gui nguyen`() {
        val json = parse(form(barcode = "893", categoryId = "c1"))
        assertEquals("893", json["barcode"])
        assertEquals("c1", json["category_id"])
    }

    @Test
    fun `sku null khong duoc gui nen may chu giu nguyen`() {
        assertFalse(parse(form(sku = null)).containsKey("sku"))
        assertEquals("SP-1", parse(form(sku = "SP-1"))["sku"])
    }

    @Test
    fun `khong gui loai san pham hay ton kho`() {
        val json = parse(form().copy(productType = ProductType.COMBO))
        assertFalse(json.containsKey("product_type"))
        assertFalse(json.containsKey("stock_quantity"))
        assertFalse(json.containsKey("id"))
    }

    @Test
    fun `cac truong so va trang thai dung ten snake_case`() {
        val json = parse(form())
        assertEquals(150_000.0, json["selling_price"])
        assertEquals(90_000.0, json["purchase_price"])
        assertEquals("STOP_SELLING", json["business_status"])
        assertEquals("DISTRIBUTION_GOODS", json["tax_category_code"])
        assertEquals(false, json["track_warranty"])
    }
}

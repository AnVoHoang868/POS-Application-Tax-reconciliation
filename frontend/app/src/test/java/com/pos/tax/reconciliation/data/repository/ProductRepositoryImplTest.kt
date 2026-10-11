package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.ProductApiService
import com.pos.tax.reconciliation.data.remote.dto.product.CategoryDto
import com.pos.tax.reconciliation.data.remote.dto.product.CategoryListDto
import com.pos.tax.reconciliation.data.remote.dto.product.ProductCreateDto
import com.pos.tax.reconciliation.data.remote.dto.product.ProductDto
import com.pos.tax.reconciliation.data.remote.dto.product.ProductImageDto
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.ComboComponentInput
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.model.product.ProductType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class ProductRepositoryImplTest {

    private val api = mockk<ProductApiService>()
    private val repo = ProductRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private fun <T> error(code: Int, errorCode: String, message: String): Response<T> = Response.error(
        code,
        """{"success":false,"message":"$message","error":{"code":"$errorCode"}}"""
            .toResponseBody("application/json".toMediaType())
    )

    private val productDto = ProductDto(
        id = "p1", sku = "SP1", name = "Chuột", sellingPrice = 150_000,
        images = listOf(ProductImageDto("i1", "/media/a.webp", true))
    )

    @Test
    fun `getCategories map danh sach`() = runTest {
        coEvery { api.listCategories() } returns ok(CategoryListDto(listOf(CategoryDto("c1", "Phụ kiện")), 1))
        val result = repo.getCategories()
        assertEquals("Phụ kiện", (result as AppResult.Success).data.single().name)
    }

    @Test
    fun `getProducts gui bo loc va cursor len may chu`() = runTest {
        val query = slot<String?>()
        val lowStock = slot<Boolean?>()
        val status = slot<String?>()
        val cursor = slot<String?>()
        coEvery {
            api.listProducts(
                query = captureNullable(query), categoryId = "c1", productType = "COMBO",
                businessStatus = captureNullable(status), lowStock = captureNullable(lowStock),
                nearExpiry = null, limit = any(), cursor = captureNullable(cursor)
            )
        } returns ok(Page(listOf(productDto), nextCursor = "next", total = 7))

        val filter = ProductFilter(
            query = "  chuột ", categoryId = "c1", productType = ProductType.COMBO,
            lowStock = true, includeStopSelling = false
        )
        val result = repo.getProducts(filter, "abc") as AppResult.Success

        assertEquals("chuột", query.captured)
        assertEquals(true, lowStock.captured)
        assertEquals("ON_SALE", status.captured)
        assertEquals("abc", cursor.captured)
        assertEquals("next", result.data.nextCursor)
        assertEquals(7L, result.data.total)
    }

    @Test
    fun `getProducts bo loc trong khong gui tham so thua`() = runTest {
        val query = slot<String?>()
        val lowStock = slot<Boolean?>()
        coEvery {
            api.listProducts(
                query = captureNullable(query), categoryId = null, productType = null, businessStatus = null,
                lowStock = captureNullable(lowStock), nearExpiry = null, limit = any(), cursor = null
            )
        } returns ok(Page(emptyList<ProductDto>()))
        repo.getProducts(ProductFilter(), null)
        assertNull(query.captured)
        assertNull(lowStock.captured)
    }

    @Test
    fun `anh san pham duoc ghep voi dia chi may chu`() = runTest {
        coEvery { api.getProduct("p1") } returns ok(productDto)
        val p = (repo.getProduct("p1") as AppResult.Success).data
        assertTrue(p.primaryImageUrl!!.endsWith("/media/a.webp"))
        assertTrue(p.primaryImageUrl!!.startsWith("http"))
    }

    @Test
    fun `createProduct gui id va khong gui ton kho`() = runTest {
        val dto = slot<ProductCreateDto>()
        coEvery { api.createProduct(capture(dto)) } returns ok(productDto)
        repo.createProduct(
            ProductForm(id = "id-1", name = "Chuột", sellingPrice = 150_000, businessStatus = BusinessStatus.ON_SALE)
        )
        assertEquals("id-1", dto.captured.id)
        assertEquals("GOODS", dto.captured.productType)
        assertEquals(150_000L, dto.captured.sellingPrice)
    }

    @Test
    fun `loi 409 SKU trung giu nguyen ma loi`() = runTest {
        coEvery { api.createProduct(any()) } returns error(409, "SKU_ALREADY_USED", "SKU đã tồn tại")
        val result = repo.createProduct(ProductForm(name = "A", sellingPrice = 1))
        val err = (result as AppResult.Failure).error as AppError.Api
        assertEquals(409, err.httpStatus)
        assertEquals("SKU_ALREADY_USED", err.code)
        assertEquals("SKU đã tồn tại", err.message)
    }

    @Test
    fun `xoa 204 khong co than van la thanh cong`() = runTest {
        coEvery { api.deleteProduct("p1") } returns Response.success(204, Unit)
        coEvery { api.deleteCategory("c1") } returns Response.success(204, Unit)
        coEvery { api.deleteImage("p1", "i1") } returns Response.success(204, Unit)
        assertTrue(repo.deleteProduct("p1") is AppResult.Success)
        assertTrue(repo.deleteCategory("c1") is AppResult.Success)
        assertTrue(repo.deleteImage("p1", "i1") is AppResult.Success)
    }

    @Test
    fun `xoa danh muc con san pham tra ve CATEGORY_NOT_EMPTY`() = runTest {
        coEvery { api.deleteCategory("c1") } returns error(422, "CATEGORY_NOT_EMPTY", "Danh mục còn sản phẩm")
        val err = (repo.deleteCategory("c1") as AppResult.Failure).error as AppError.Api
        assertEquals("CATEGORY_NOT_EMPTY", err.code)
    }

    @Test
    fun `xoa san pham con ton tra ve PRODUCT_HAS_STOCK`() = runTest {
        coEvery { api.deleteProduct("p1") } returns error(422, "PRODUCT_HAS_STOCK", "Còn tồn kho")
        val err = (repo.deleteProduct("p1") as AppResult.Failure).error as AppError.Api
        assertEquals("PRODUCT_HAS_STOCK", err.code)
    }

    @Test
    fun `setCombo gui thanh phan dung dinh dang`() = runTest {
        val body = slot<com.pos.tax.reconciliation.data.remote.dto.product.ComboUpdateDto>()
        coEvery { api.setCombo("p1", capture(body)) } returns ok(productDto)
        repo.setCombo("p1", listOf(ComboComponentInput("a", 1.0), ComboComponentInput("b", 2.5)))
        assertEquals(listOf("a", "b"), body.captured.components.map { it.productId })
        assertEquals(2.5, body.captured.components[1].quantity, 0.0)
        coVerify(exactly = 1) { api.setCombo(any(), any()) }
    }

    @Test
    fun `loi mang tra ve AppError Network`() = runTest {
        coEvery { api.getProduct(any()) } throws java.io.IOException("boom")
        val err = (repo.getProduct("p1") as AppResult.Failure).error
        assertTrue(err is AppError.Network)
    }
}

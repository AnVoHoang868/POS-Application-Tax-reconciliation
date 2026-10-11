package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import com.pos.tax.reconciliation.ui.feature.products.sampleProduct
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductUseCasesTest {

    private val repo = mockk<ProductRepository>()

    @Test
    fun `tao moi sinh id UUIDv7 khi form chua co id`() = runTest {
        val form = slot<ProductForm>()
        coEvery { repo.createProduct(capture(form)) } returns AppResult.Success(sampleProduct())
        SaveProductUseCase(repo)(ProductForm(name = "A", sellingPrice = 1), isEdit = false)
        assertNotNull(form.captured.id)
        assertEquals(36, form.captured.id!!.length)
    }

    @Test
    fun `tao moi giu nguyen id da co de gui lai khong tao trung`() = runTest {
        val form = slot<ProductForm>()
        coEvery { repo.createProduct(capture(form)) } returns AppResult.Success(sampleProduct())
        SaveProductUseCase(repo)(ProductForm(id = "keep-me", name = "A", sellingPrice = 1), isEdit = false)
        assertEquals("keep-me", form.captured.id)
    }

    @Test
    fun `sua goi updateProduct theo id`() = runTest {
        coEvery { repo.updateProduct("p1", any()) } returns AppResult.Success(sampleProduct())
        val result = SaveProductUseCase(repo)(ProductForm(id = "p1", name = "A", sellingPrice = 1), isEdit = true)
        assertTrue(result is AppResult.Success)
        coVerify(exactly = 0) { repo.createProduct(any()) }
    }

    @Test
    fun `luu danh muc moi hay cu tuy theo id va cat khoang trang`() = runTest {
        coEvery { repo.createCategory("Phụ kiện", null) } returns AppResult.Success(
            com.pos.tax.reconciliation.domain.model.product.Category("c1", "Phụ kiện", null, true)
        )
        coEvery { repo.updateCategory("c1", "Mới", "", null) } returns AppResult.Success(
            com.pos.tax.reconciliation.domain.model.product.Category("c1", "Mới", null, true)
        )
        assertTrue(SaveCategoryUseCase(repo)(null, "  Phụ kiện ", "  ") is AppResult.Success)
        assertTrue(SaveCategoryUseCase(repo)("c1", " Mới ", "") is AppResult.Success)
    }

    @Test
    fun `tra cuu ma vach cat khoang trang`() = runTest {
        coEvery { repo.getProductByBarcode("893") } returns AppResult.Success(sampleProduct())
        assertTrue(GetProductByBarcodeUseCase(repo)(" 893 ") is AppResult.Success)
    }
}

package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.local.room.ProductCacheDao
import com.pos.tax.reconciliation.data.local.room.ProductCacheEntity
import com.pos.tax.reconciliation.data.remote.api.ProductApiService
import com.pos.tax.reconciliation.data.remote.dto.product.ProductDto
import com.pos.tax.reconciliation.data.sync.CatalogSyncManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/** QA M2 chạy lại 2026-10-27, O-04: máy chủ nay trả cả sản phẩm STOP_SELLING; ứng dụng phải chặn không cho vào giỏ. */
class CatalogRepositoryImplBarcodeTest {

    private val dao = mockk<ProductCacheDao>(relaxed = true)
    private val api = mockk<ProductApiService>()
    private val sync = mockk<CatalogSyncManager>(relaxed = true)
    private val token = mockk<TokenManager>()
    private val repo = CatalogRepositoryImpl(dao, api, sync, token)

    private fun dto(status: String) = ProductDto(id = "p1", sku = "NB", barcode = "NBB-1", name = "Ngung ban", businessStatus = status)

    private fun cached(status: String) = ProductCacheEntity(
        productId = "p1", storeId = "s1", sku = "NB", barcode = "NBB-1", name = "Ngung ban", searchKey = "ngung ban nb",
        unit = null, productType = "GOODS", sellingPrice = 5000, trackWarranty = false, warrantyDays = 0,
        trackExpiry = false, categoryId = null, imageUrl = null, businessStatus = status, updatedAt = null
    )

    @Test
    fun `by-barcode tra STOP_SELLING thi bao PRODUCT_NOT_SELLABLE va go khoi bo dem`() = runTest {
        coEvery { token.getStoreId() } returns "s1"
        coEvery { dao.findByBarcode("s1", "NBB-1") } returns null
        coEvery { api.getByBarcode("NBB-1") } returns Response.success(ApiEnvelope(success = true, data = dto("STOP_SELLING")))

        val result = repo.findByBarcode("  NBB-1 ")

        val err = (result as AppResult.Failure).error as AppError.Api
        assertEquals("PRODUCT_NOT_SELLABLE", err.code)
        coVerify { dao.deleteByIds(listOf("p1")) }
        coVerify(exactly = 0) { dao.upsertAll(any()) }
    }

    @Test
    fun `bo dem co san pham STOP_SELLING thi van goi may chu va bao khong ban duoc`() = runTest {
        coEvery { token.getStoreId() } returns "s1"
        coEvery { dao.findByBarcode("s1", "NBB-1") } returns cached("STOP_SELLING")
        coEvery { api.getByBarcode("NBB-1") } returns Response.success(ApiEnvelope(success = true, data = dto("STOP_SELLING")))

        val result = repo.findByBarcode("NBB-1")

        assertTrue(result is AppResult.Failure)
        coVerify(exactly = 1) { api.getByBarcode("NBB-1") }
    }

    @Test
    fun `by-barcode tra ON_SALE thi vao bo dem va thanh cong`() = runTest {
        coEvery { token.getStoreId() } returns "s1"
        coEvery { dao.findByBarcode("s1", "NBB-1") } returns null
        coEvery { api.getByBarcode("NBB-1") } returns Response.success(ApiEnvelope(success = true, data = dto("ON_SALE")))

        val result = repo.findByBarcode("NBB-1")

        assertEquals("p1", (result as AppResult.Success).data.id)
        coVerify { dao.upsertAll(any()) }
    }
}

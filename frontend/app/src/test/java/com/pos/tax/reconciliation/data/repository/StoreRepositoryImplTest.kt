package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.remote.api.StoreApiService
import com.pos.tax.reconciliation.data.remote.dto.store.StoreDto
import com.pos.tax.reconciliation.data.remote.dto.store.StoreUpdateRequestDto
import com.pos.tax.reconciliation.domain.model.store.UpdateStoreParams
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class StoreRepositoryImplTest {

    private val api = mockk<StoreApiService>()
    private val repo = StoreRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private val storeDto = StoreDto(
        id = "store-1",
        name = "Cửa hàng A",
        taxCode = "0101234567",
        businessType = "RETAIL",
        taxFilingPeriod = "QUARTER",
        phone = "0901234567",
        email = "store@test.vn",
        address = "123 Pho Hue"
    )

    @Test
    fun `getStore goi StoreApiService va tra ve domain Store`() = runTest {
        coEvery { api.getStore() } returns ok(storeDto)

        val result = repo.getStore()

        assertTrue(result is AppResult.Success)
        val store = (result as AppResult.Success).data
        assertEquals("store-1", store.id)
        assertEquals("Cửa hàng A", store.name)
        assertEquals("0101234567", store.taxCode)
    }

    @Test
    fun `updateStore map dung tham so sang StoreUpdateRequestDto`() = runTest {
        val captured = slot<StoreUpdateRequestDto>()
        coEvery { api.updateStore(capture(captured)) } returns ok(storeDto.copy(name = "Cửa hàng A Mới"))

        val params = UpdateStoreParams(
            name = "Cửa hàng A Mới",
            taxCode = "0101234567",
            businessType = "RETAIL",
            taxFilingPeriod = "MONTH",
            phone = "0911222333",
            email = "new@test.vn",
            address = "456 Tran Phu"
        )
        val result = repo.updateStore(params)

        assertTrue(result is AppResult.Success)
        assertEquals("Cửa hàng A Mới", captured.captured.name)
        assertEquals("MONTH", captured.captured.taxFilingPeriod)
        assertEquals("0911222333", captured.captured.phone)
        assertEquals("new@test.vn", captured.captured.email)
    }
}

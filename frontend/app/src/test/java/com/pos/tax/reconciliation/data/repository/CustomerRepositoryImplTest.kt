package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.CustomerApiService
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerCreateDto
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerDetailDto
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerDto
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerUpdateDto
import com.pos.tax.reconciliation.domain.model.customer.CreateCustomerParams
import com.pos.tax.reconciliation.domain.model.customer.CustomerFilter
import com.pos.tax.reconciliation.domain.model.customer.UpdateCustomerParams
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class CustomerRepositoryImplTest {

    private val api = mockk<CustomerApiService>()
    private val repo = CustomerRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private val dto = CustomerDto(id = "c1", name = "An", phone = "0981234567", loyaltyPoints = 12, status = "ACTIVE")

    @Test
    fun `list bo khoang trang cua tu khoa va map trang ket qua`() = runTest {
        coEvery { api.list(any(), any(), any(), any()) } returns ok(Page(listOf(dto), "next", 5L))

        val result = repo.list(CustomerFilter(query = "  098  ", status = "ACTIVE"), cursor = "cur")

        coVerify { api.list(query = "098", status = "ACTIVE", limit = 30, cursor = "cur") }
        val page = (result as AppResult.Success).data
        assertEquals("c1", page.items.single().id)
        assertEquals(12, page.items.single().loyaltyPoints)
        assertEquals("next", page.nextCursor)
        assertEquals(5L, page.total)
    }

    @Test
    fun `list voi tu khoa rong khong gui q`() = runTest {
        coEvery { api.list(any(), any(), any(), any()) } returns ok(Page<CustomerDto>(emptyList(), null, 0L))
        repo.list(CustomerFilter(query = "   "), cursor = null)
        coVerify { api.list(query = null, status = null, limit = 30, cursor = null) }
    }

    @Test
    fun `create gui id do client sinh va bo cac truong rong`() = runTest {
        val body = slot<CustomerCreateDto>()
        coEvery { api.create(capture(body)) } returns ok(dto)

        repo.create(CreateCustomerParams("id-1", "  An  ", "", " ", "", null))

        assertEquals("id-1", body.captured.id)
        assertEquals("An", body.captured.name)
        assertNull(body.captured.phone)
        assertNull(body.captured.email)
        assertNull(body.captured.address)
        assertNull(body.captured.note)
    }

    @Test
    fun `update gui chuoi rong de xoa truong va trang thai`() = runTest {
        val body = slot<CustomerUpdateDto>()
        coEvery { api.update("c1", capture(body)) } returns ok(dto.copy(status = "INACTIVE"))

        val result = repo.update("c1", UpdateCustomerParams("An", "", "", "", "", isActive = false))

        assertEquals("", body.captured.phone)
        assertEquals("INACTIVE", body.captured.status)
        assertFalse((result as AppResult.Success).data.isActive)
    }

    @Test
    fun `get map so don va tong chi tieu`() = runTest {
        coEvery { api.get("c1") } returns ok(
            CustomerDetailDto(id = "c1", name = "An", orderCount = 3, totalSpent = 450_000L)
        )
        val detail = (repo.get("c1") as AppResult.Success).data
        assertEquals(3, detail.orderCount)
        assertEquals(450_000L, detail.totalSpent)
    }

    @Test
    fun `delete thanh cong voi 204`() = runTest {
        coEvery { api.delete("c1") } returns Response.success(204, Unit)
        assertTrue(repo.delete("c1") is AppResult.Success)
    }
}

package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.PosApiService
import com.pos.tax.reconciliation.data.remote.dto.pos.InvoiceSummaryDto
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/** What the invoice list sends to the server, including the product and payment method added for the reports. */
class PosRepositoryImplInvoicesTest {

    private val api = mockk<PosApiService>()
    private val repo = PosRepositoryImpl(api)

    private fun page() = Response.success(
        ApiEnvelope(success = true, data = Page(listOf(InvoiceSummaryDto(id = "i1", invoiceCode = "HD-1", status = "COMPLETED")), "next", 7L))
    )

    @Test
    fun `a plain filter sends no product and no payment method`() = runTest {
        coEvery { api.invoices(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns page()
        val result = repo.invoices(InvoiceFilter(), cursor = null) as AppResult.Success
        assertEquals("i1", result.data.items.single().id)
        assertEquals("next", result.data.nextCursor)
        coVerify { api.invoices(query = null, status = null, fromDate = null, toDate = null, limit = any(), cursor = null, productId = null, paymentMethod = null, dateBasis = null) }
    }

    @Test
    fun `the report filter sends the status, the days, the product, the method and the cursor`() = runTest {
        coEvery { api.invoices(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns page()
        val filter = InvoiceFilter(
            query = " 0901 ", status = InvoiceStatus.COMPLETED, fromDate = "2026-11-01", toDate = "2026-11-26",
            productId = "p1", paymentMethod = "VIETQR", dateBasis = "completed"
        )
        repo.invoices(filter, cursor = "c1")
        coVerify {
            api.invoices(
                query = "0901", status = "COMPLETED", fromDate = "2026-11-01", toDate = "2026-11-26",
                limit = any(), cursor = "c1", productId = "p1", paymentMethod = "VIETQR", dateBasis = "completed"
            )
        }
    }

    @Test
    fun `a blank search is not sent`() = runTest {
        coEvery { api.invoices(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns page()
        assertTrue(repo.invoices(InvoiceFilter(query = "   "), null) is AppResult.Success)
        coVerify { api.invoices(query = null, status = any(), fromDate = any(), toDate = any(), limit = any(), cursor = any(), productId = any(), paymentMethod = any(), dateBasis = any()) }
    }
}

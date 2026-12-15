package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.PosApiService
import com.pos.tax.reconciliation.data.remote.dto.pos.InvoiceSummaryDto
import com.pos.tax.reconciliation.data.remote.dto.pos.StockLevelDto
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.OverpaidStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal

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

    @Test
    fun `stock levels are asked by chunks of 100 ids and null means unlimited`() = runTest {
        val ids = (1..150).map { "p$it" }
        coEvery { api.stock(any()) } answers {
            val asked = firstArg<List<String>>()
            Response.success(ApiEnvelope(success = true, data = asked.map { StockLevelDto(it, if (it == "p1") null else "2.000") }))
        }
        val levels = (repo.stockLevels(ids + "p1") as AppResult.Success).data
        assertEquals(150, levels.size)
        assertNull(levels.getValue("p1").sellable)
        assertEquals(0, BigDecimal("2").compareTo(levels.getValue("p150").sellable))
        coVerify(exactly = 1) { api.stock(ids.take(100)) }
        coVerify(exactly = 1) { api.stock(ids.drop(100)) }
    }

    @Test
    fun `the overpaid amount and status reach the invoice summary`() {
        val dto = InvoiceSummaryDto(id = "i1", status = "COMPLETED", overpaidAmount = 21_000, overpaidStatus = "UNHANDLED")
        val summary = dto.toDomain()
        assertEquals(21_000L, summary.overpaidAmount)
        assertEquals(OverpaidStatus.UNHANDLED, summary.overpaidStatus)
        assertTrue(summary.hasOverpaid)
        assertNull(InvoiceSummaryDto(id = "i2").toDomain().overpaidStatus)
    }
}

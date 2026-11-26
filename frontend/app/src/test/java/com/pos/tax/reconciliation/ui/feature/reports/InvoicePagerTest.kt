package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoicesUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cursor paging shared by the revenue screen and the product drill-down, and the filter it sends. */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoicePagerTest {

    private val getInvoices = mockk<GetInvoicesUseCase>()
    private val state = MutableStateFlow(InvoiceListState())
    private val pager = InvoicePager(TestScope(UnconfinedTestDispatcher()), state, getInvoices, { it }, { _, v -> v })
    private val filter = reportInvoiceFilter(TEST_THIS_MONTH)

    private val items get() = state.value.items.map { it.id }

    @Test
    fun `filter asks for completed invoices of the days, with the product and method when given`() {
        val plain = reportInvoiceFilter(TEST_THIS_MONTH)
        assertEquals(InvoiceFilter(query = "", status = InvoiceStatus.COMPLETED, fromDate = "2026-11-01", toDate = "2026-11-26", dateBasis = "completed"), plain)
        assertNull(plain.productId)
        assertNull(plain.paymentMethod)
        assertEquals("completed", plain.dateBasis)

        val narrowed = reportInvoiceFilter(TEST_THIS_MONTH, query = "  0901  ", payment = PaymentFilter.VIETQR, productId = "p1")
        assertEquals("0901", narrowed.query)
        assertEquals("VIETQR", narrowed.paymentMethod)
        assertEquals("p1", narrowed.productId)
    }

    @Test
    fun `the skeleton shows until the first answer and an empty answer is the empty state`() {
        val gate = CompletableDeferred<AppResult<PagedResult<InvoiceSummary>>>()
        coEvery { getInvoices(filter, null) } coAnswers { gate.await() }
        pager.reload(filter)
        assertTrue(state.value.isInitial)

        gate.complete(AppResult.Success(invoicePage(emptyList(), null)))
        assertTrue(state.value.isEmpty)
        assertFalse(state.value.isInitial)
    }

    @Test
    fun `load more follows the cursor, appends and stops on the last page`() {
        coEvery { getInvoices(filter, null) } returns AppResult.Success(invoicePage(listOf("a", "b"), "c1"))
        coEvery { getInvoices(filter, "c1") } returns AppResult.Success(invoicePage(listOf("c"), null))
        pager.reload(filter)
        assertTrue(state.value.hasMore)

        pager.loadMore()
        assertEquals(listOf("a", "b", "c"), items)
        assertFalse(state.value.hasMore)
        assertFalse(state.value.isLoadingMore)

        pager.loadMore()
        coVerify(exactly = 1) { getInvoices(filter, "c1") }
    }

    @Test
    fun `a second load more while one runs sends one request`() {
        coEvery { getInvoices(filter, null) } returns AppResult.Success(invoicePage(listOf("a"), "c1"))
        val gate = CompletableDeferred<AppResult<PagedResult<InvoiceSummary>>>()
        coEvery { getInvoices(filter, "c1") } coAnswers { gate.await() }
        pager.reload(filter)
        pager.loadMore()
        assertTrue(state.value.isLoadingMore)
        pager.loadMore()
        gate.complete(AppResult.Success(invoicePage(listOf("b"), null)))
        coVerify(exactly = 1) { getInvoices(filter, "c1") }
        assertEquals(listOf("a", "b"), items)
    }

    @Test
    fun `a failed first page is a blocking error and retry loads it again`() {
        coEvery { getInvoices(filter, null) } returns AppResult.Failure(AppError.Network())
        pager.reload(filter)
        assertEquals(ReportError.Network, state.value.error)
        assertFalse(state.value.isInitial)

        coEvery { getInvoices(filter, null) } returns AppResult.Success(invoicePage(listOf("a"), null))
        pager.retry()
        assertNull(state.value.error)
        assertEquals(listOf("a"), items)
    }

    @Test
    fun `a failed next page keeps the rows and retry fetches that page`() {
        coEvery { getInvoices(filter, null) } returns AppResult.Success(invoicePage(listOf("a"), "c1"))
        coEvery { getInvoices(filter, "c1") } returns AppResult.Failure(AppError.Network())
        pager.reload(filter)
        pager.loadMore()
        assertTrue(state.value.moreFailed)
        assertNull(state.value.error)
        assertEquals(listOf("a"), items)

        coEvery { getInvoices(filter, "c1") } returns AppResult.Success(invoicePage(listOf("b"), null))
        pager.retry()
        assertFalse(state.value.moreFailed)
        assertEquals(listOf("a", "b"), items)
    }

    @Test
    fun `a new filter starts again from the first page and drops the old rows`() {
        coEvery { getInvoices(filter, null) } returns AppResult.Success(invoicePage(listOf("a"), "c1"))
        val cash = reportInvoiceFilter(TEST_THIS_MONTH, payment = PaymentFilter.CASH)
        coEvery { getInvoices(cash, null) } returns AppResult.Success(invoicePage(listOf("z"), null))
        pager.reload(filter)
        pager.reload(cash)
        assertEquals(listOf("z"), items)
        assertFalse(state.value.hasMore)

        pager.loadMore()
        coVerify(exactly = 0) { getInvoices(any(), "c1") }
    }
}

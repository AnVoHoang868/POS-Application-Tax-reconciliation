package com.pos.tax.reconciliation.ui.feature.reports.productinvoices

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoicesUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ARG_FROM
import com.pos.tax.reconciliation.ui.feature.reports.ARG_PRODUCT_ID
import com.pos.tax.reconciliation.ui.feature.reports.ARG_PRODUCT_NAME
import com.pos.tax.reconciliation.ui.feature.reports.ARG_TO
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.TEST_LAST_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.TEST_THIS_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.invoicePage
import com.pos.tax.reconciliation.ui.feature.reports.reportChecker
import com.pos.tax.reconciliation.ui.feature.reports.reportInvoiceFilter
import com.pos.tax.reconciliation.ui.feature.reports.testClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Invoices that sold one product: the product and period come from the navigation arguments. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProductInvoicesViewModelTest {

    private val getInvoices = mockk<GetInvoicesUseCase>()
    private val forProduct = reportInvoiceFilter(TEST_THIS_MONTH, productId = "p1")

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getInvoices(any<InvoiceFilter>(), null) } returns AppResult.Success(invoicePage(listOf("a", "b"), cursor = null))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun args(from: String? = null, to: String? = null) = SavedStateHandle(
        buildMap {
            put(ARG_PRODUCT_ID, "p1")
            put(ARG_PRODUCT_NAME, "Sữa tươi")
            from?.let { put(ARG_FROM, it) }
            to?.let { put(ARG_TO, it) }
        }
    )

    private fun vm(saved: SavedStateHandle = args(), flags: List<String> = listOf(Permissions.REPORT_VIEW)) =
        ProductInvoicesViewModel(saved, testClock, reportChecker(flags), getInvoices)

    @Test
    fun `it asks for the completed invoices of the product in the period`() {
        val s = vm().uiState.value
        assertEquals("p1", s.productId)
        assertEquals("Sữa tươi", s.productName)
        assertEquals(TEST_THIS_MONTH, s.period.range)
        assertEquals(listOf("a", "b"), s.invoices.items.map { it.id })
        coVerify(exactly = 1) { getInvoices(forProduct, null) }
    }

    @Test
    fun `the period of the arguments is used`() {
        vm(args("2026-10-01", "2026-10-31"))
        coVerify(exactly = 1) { getInvoices(reportInvoiceFilter(TEST_LAST_MONTH, productId = "p1"), null) }
    }

    @Test
    fun `without report view nothing is requested`() {
        assertTrue(vm(flags = listOf(Permissions.SALE_CREATE)).uiState.value.access.noPermission)
        coVerify(exactly = 0) { getInvoices(any<InvoiceFilter>(), any()) }
    }

    @Test
    fun `changing the period reloads the list for the same product`() {
        val vm = vm()
        vm.onEvent(ProductInvoicesUiEvent.OnPeriod(PeriodEvent.OnQuick(QuickRange.LastMonth)))
        coVerify(exactly = 1) { getInvoices(reportInvoiceFilter(TEST_LAST_MONTH, productId = "p1"), null) }
    }

    @Test
    fun `load more appends the next page`() {
        coEvery { getInvoices(forProduct, null) } returns AppResult.Success(invoicePage(listOf("a"), "c1"))
        coEvery { getInvoices(forProduct, "c1") } returns AppResult.Success(invoicePage(listOf("b"), null))
        val vm = vm()
        vm.onEvent(ProductInvoicesUiEvent.OnLoadMore)
        assertEquals(listOf("a", "b"), vm.uiState.value.invoices.items.map { it.id })
    }

    @Test
    fun `a failure is a blocking error and retry loads again, also when the network is back`() {
        coEvery { getInvoices(any<InvoiceFilter>(), null) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(ReportError.Network, vm.uiState.value.invoices.error)

        coEvery { getInvoices(any<InvoiceFilter>(), null) } returns AppResult.Success(invoicePage(listOf("a"), null))
        vm.onEvent(ProductInvoicesUiEvent.OnConnectivityChanged(false))
        vm.onEvent(ProductInvoicesUiEvent.OnConnectivityChanged(true))
        assertNull(vm.uiState.value.invoices.error)
        assertEquals(listOf("a"), vm.uiState.value.invoices.items.map { it.id })
    }
}

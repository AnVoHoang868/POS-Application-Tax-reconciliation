package com.pos.tax.reconciliation.ui.feature.reports.revenue

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoicesUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetRevenueReportUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ARG_FROM
import com.pos.tax.reconciliation.ui.feature.reports.ARG_TO
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.ReportMessage
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEffect
import com.pos.tax.reconciliation.ui.feature.reports.TEST_LAST_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.TEST_THIS_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.TEST_TODAY
import com.pos.tax.reconciliation.ui.feature.reports.invoicePage
import com.pos.tax.reconciliation.ui.feature.reports.reportChecker
import com.pos.tax.reconciliation.ui.feature.reports.reportInvoiceFilter
import com.pos.tax.reconciliation.ui.feature.reports.revenueReport
import com.pos.tax.reconciliation.ui.feature.reports.testClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Revenue sub screen: the chart and the invoice list share the period and the payment method; search and bucket size
 * touch only one of them; the period comes from the navigation arguments.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RevenueViewModelTest {

    private val getRevenue = mockk<GetRevenueReportUseCase>()
    private val getInvoices = mockk<GetInvoicesUseCase>()
    private val plain = reportInvoiceFilter(TEST_THIS_MONTH)

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Success(revenueReport())
        coEvery { getInvoices(any<InvoiceFilter>(), null) } returns AppResult.Success(invoicePage(listOf("a", "b"), cursor = null))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = reportChecker(), saved: SavedStateHandle = SavedStateHandle()) =
        RevenueViewModel(saved, testClock, checker, getRevenue, getInvoices).also { dispatcher.scheduler.runCurrent() }

    @Test
    fun `it loads the revenue and the first page of completed invoices for the period`() {
        val s = vm().uiState.value
        assertEquals(TEST_THIS_MONTH, s.period.range)
        assertNotNull(s.revenue.data)
        assertEquals(listOf("a", "b"), s.invoices.items.map { it.id })
        coVerify(exactly = 1) { getRevenue(TEST_THIS_MONTH, RevenueGroupBy.DAY, PaymentFilter.ALL) }
        coVerify(exactly = 1) { getInvoices(plain, null) }
    }

    @Test
    fun `the period comes from the navigation arguments`() {
        val saved = SavedStateHandle(mapOf(ARG_FROM to "2026-10-01", ARG_TO to "2026-10-31"))
        val s = vm(saved = saved).uiState.value
        assertEquals(TEST_LAST_MONTH, s.period.range)
        coVerify { getInvoices(reportInvoiceFilter(TEST_LAST_MONTH), null) }
    }

    @Test
    fun `without report view nothing is requested`() {
        val vm = vm(reportChecker(listOf(Permissions.SALE_CREATE)))
        assertTrue(vm.uiState.value.access.noPermission)
        coVerify(exactly = 0) { getRevenue(any(), any(), any()) }
        coVerify(exactly = 0) { getInvoices(any<InvoiceFilter>(), any()) }
    }

    @Test
    fun `the payment filter applies to the chart and to the list`() {
        val vm = vm()
        vm.onEvent(RevenueUiEvent.OnOpenFilter)
        assertTrue(vm.uiState.value.showFilterSheet)
        vm.onEvent(RevenueUiEvent.OnPaymentSelected(PaymentFilter.CASH))
        dispatcher.scheduler.runCurrent()
        assertFalse(vm.uiState.value.showFilterSheet)
        assertTrue(vm.uiState.value.filterActive)
        coVerify(exactly = 1) { getRevenue(TEST_THIS_MONTH, RevenueGroupBy.DAY, PaymentFilter.CASH) }
        coVerify(exactly = 1) { getInvoices(reportInvoiceFilter(TEST_THIS_MONTH, payment = PaymentFilter.CASH), null) }
    }

    @Test
    fun `the bucket size reloads the chart only`() {
        val vm = vm()
        vm.onEvent(RevenueUiEvent.OnGroupBySelected(RevenueGroupBy.WEEK))
        dispatcher.scheduler.runCurrent()
        coVerify(exactly = 1) { getRevenue(TEST_THIS_MONTH, RevenueGroupBy.WEEK, PaymentFilter.ALL) }
        coVerify(exactly = 1) { getInvoices(any<InvoiceFilter>(), null) }
    }

    @Test
    fun `typing in the search box reloads the list once after a pause and keeps the chart`() {
        val vm = vm()
        vm.onEvent(RevenueUiEvent.OnQueryChanged("09"))
        vm.onEvent(RevenueUiEvent.OnQueryChanged("0901"))
        dispatcher.scheduler.advanceTimeBy(100)
        coVerify(exactly = 1) { getInvoices(any<InvoiceFilter>(), null) }

        dispatcher.scheduler.advanceTimeBy(400)
        dispatcher.scheduler.runCurrent()
        coVerify(exactly = 1) { getInvoices(reportInvoiceFilter(TEST_THIS_MONTH, query = "0901"), null) }
        coVerify(exactly = 1) { getRevenue(any(), any(), any()) }
    }

    @Test
    fun `changing the period reloads both and resets the bucket size`() {
        val vm = vm()
        vm.onEvent(RevenueUiEvent.OnGroupBySelected(RevenueGroupBy.MONTH))
        vm.onEvent(RevenueUiEvent.OnPeriod(PeriodEvent.OnQuick(QuickRange.Last7Days)))
        dispatcher.scheduler.runCurrent()
        val last7 = ReportRange(VnDate(2026, 11, 20), TEST_TODAY)
        val s = vm.uiState.value
        assertEquals(last7, s.period.range)
        assertNull(s.groupByOverride)
        coVerify(exactly = 1) { getRevenue(last7, RevenueGroupBy.DAY, PaymentFilter.ALL) }
        coVerify(exactly = 1) { getInvoices(reportInvoiceFilter(last7), null) }
    }

    @Test
    fun `a refused range changes nothing`() {
        val vm = vm()
        vm.onEvent(RevenueUiEvent.OnPeriod(PeriodEvent.OnCustom(TEST_TODAY.plusDays(-366), TEST_TODAY)))
        dispatcher.scheduler.runCurrent()
        assertTrue(vm.uiState.value.period.refused)
        assertEquals(TEST_THIS_MONTH, vm.uiState.value.period.range)
        coVerify(exactly = 1) { getInvoices(any<InvoiceFilter>(), null) }
    }

    @Test
    fun `the default bucket size follows the length of the range`() {
        val vm = vm()
        vm.onEvent(RevenueUiEvent.OnPeriod(PeriodEvent.OnCustom(VnDate(2026, 1, 1), TEST_TODAY)))
        assertEquals(RevenueGroupBy.MONTH, vm.uiState.value.groupBy)
    }

    @Test
    fun `an error of the chart and one of the list are shown separately and retried separately`() {
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Failure(AppError.Api(400, "REPORT_RANGE_TOO_LARGE", "x"))
        coEvery { getInvoices(any<InvoiceFilter>(), null) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(ReportError.RangeInvalid, vm.uiState.value.revenue.error)
        assertEquals(ReportError.Network, vm.uiState.value.invoices.error)

        coEvery { getInvoices(any<InvoiceFilter>(), null) } returns AppResult.Success(invoicePage(listOf("a"), null))
        vm.onEvent(RevenueUiEvent.OnRetryInvoices)
        dispatcher.scheduler.runCurrent()
        assertNull(vm.uiState.value.invoices.error)
        assertEquals(ReportError.RangeInvalid, vm.uiState.value.revenue.error)
    }

    @Test
    fun `load more appends the next page of invoices`() {
        coEvery { getInvoices(plain, null) } returns AppResult.Success(invoicePage(listOf("a"), "c1"))
        coEvery { getInvoices(plain, "c1") } returns AppResult.Success(invoicePage(listOf("b"), null))
        val vm = vm()
        vm.onEvent(RevenueUiEvent.OnLoadMoreInvoices)
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf("a", "b"), vm.uiState.value.invoices.items.map { it.id })
    }

    @Test
    fun `a failed reload of the chart keeps the figure and tells the user`() = runTest(dispatcher) {
        val vm = vm()
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(RevenueUiEvent.OnGroupBySelected(RevenueGroupBy.WEEK))
            assertEquals(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed), awaitItem())
        }
        assertNotNull(vm.uiState.value.revenue.data)
        assertNull(vm.uiState.value.revenue.error)
    }

    @Test
    fun `back online retries what failed`() {
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Success(revenueReport())
        vm.onEvent(RevenueUiEvent.OnConnectivityChanged(false))
        vm.onEvent(RevenueUiEvent.OnConnectivityChanged(true))
        dispatcher.scheduler.runCurrent()
        assertNotNull(vm.uiState.value.revenue.data)
    }
}

package com.pos.tax.reconciliation.ui.feature.reports

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.domain.usecase.reports.GetCashflowReportUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetInventoryValuationUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetProfitLossUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetRevenueReportUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetTopProductsUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
 * Reports tab (cards): parallel loading with one state per card, the period (366-day limit, saved state), the
 * "compared with last period" figure, one test per error code, permissions and the stock card ignoring the period.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModelTest {

    private val getRevenue = mockk<GetRevenueReportUseCase>()
    private val getProfitLoss = mockk<GetProfitLossUseCase>()
    private val getCashflow = mockk<GetCashflowReportUseCase>()
    private val getTop = mockk<GetTopProductsUseCase>()
    private val getInventory = mockk<GetInventoryValuationUseCase>()

    private val previousMonth = ReportRange(VnDate(2026, 10, 6), VnDate(2026, 10, 31))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getRevenue(TEST_THIS_MONTH, any(), any()) } returns AppResult.Success(revenueReport(net = 1_000_000))
        coEvery { getRevenue(previousMonth, any(), any()) } returns AppResult.Success(revenueReport(net = 800_000))
        coEvery { getProfitLoss(any()) } returns AppResult.Success(profitLoss())
        coEvery { getCashflow(any()) } returns AppResult.Success(cashflowReport())
        coEvery { getTop(any(), any()) } returns AppResult.Success(listOf(topProduct("p1")))
        coEvery { getInventory(null, any()) } returns AppResult.Success(inventoryPage(listOf("i1", "i2"), cursor = null))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = reportChecker(), saved: SavedStateHandle = SavedStateHandle()) =
        ReportsViewModel(saved, testClock, checker, getRevenue, getProfitLoss, getCashflow, getTop, getInventory)

    // ---- permissions and first load

    @Test
    fun `with report view every card loads at once for this month`() {
        val s = vm().uiState.value
        assertTrue(s.access.loaded && s.access.canView)
        assertEquals(TEST_THIS_MONTH, s.period.range)
        assertNotNull(s.revenue.data)
        assertNotNull(s.profitLoss.data)
        assertNotNull(s.cashflow.data)
        assertNotNull(s.top.data)
        assertNotNull(s.inventory.data)
        coVerify(exactly = 1) { getRevenue(TEST_THIS_MONTH, RevenueGroupBy.DAY, PaymentFilter.ALL) }
        coVerify(exactly = 1) { getTop(TEST_THIS_MONTH, ProductRank.QUANTITY) }
        coVerify(exactly = 1) { getInventory(null, false) }
    }

    @Test
    fun `without report view nothing is requested and the screen shows no permission`() {
        val vm = vm(reportChecker(listOf(Permissions.SALE_CREATE)))
        assertTrue(vm.uiState.value.access.noPermission)
        coVerify(exactly = 0) { getRevenue(any(), any(), any()) }
        coVerify(exactly = 0) { getInventory(any(), any()) }
    }

    @Test
    fun `flags not loaded yet is not shown as no permission and loads once they arrive`() {
        val checker = PermissionChecker()
        val vm = vm(checker)
        assertFalse(vm.uiState.value.access.loaded)
        assertFalse(vm.uiState.value.access.noPermission)
        coVerify(exactly = 0) { getRevenue(any(), any(), any()) }
        checker.update(listOf(Permissions.REPORT_VIEW))
        assertNotNull(vm.uiState.value.revenue.data)
    }

    // ---- cards fail on their own

    @Test
    fun `one failing card does not hide the others`() {
        coEvery { getProfitLoss(any()) } returns AppResult.Failure(AppError.Network())
        val s = vm().uiState.value
        assertEquals(ReportError.Network, s.profitLoss.error)
        assertNotNull(s.revenue.data)
        assertNotNull(s.cashflow.data)
    }

    private fun failRevenueWith(error: AppError): ReportsViewModel {
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Failure(error)
        return vm()
    }

    private fun api(code: String, status: Int = 400) = AppError.Api(status, code, "message that must never be matched")

    @Test
    fun `range too large and validation failed ask for another period`() {
        assertEquals(ReportError.RangeInvalid, failRevenueWith(api("REPORT_RANGE_TOO_LARGE")).uiState.value.revenue.error)
        assertEquals(ReportError.RangeInvalid, failRevenueWith(api("VALIDATION_FAILED")).uiState.value.revenue.error)
    }

    @Test
    fun `entitlement required and permission denied have their own kinds`() {
        assertEquals(ReportError.Entitlement, failRevenueWith(api("ENTITLEMENT_REQUIRED", 403)).uiState.value.revenue.error)
        assertEquals(ReportError.Permission, failRevenueWith(api("PERMISSION_DENIED", 403)).uiState.value.revenue.error)
    }

    @Test
    fun `network, timeout, unknown code and unknown throwable map to their kinds`() {
        assertEquals(ReportError.Network, failRevenueWith(AppError.Network()).uiState.value.revenue.error)
        assertEquals(ReportError.Timeout, failRevenueWith(AppError.Network(isTimeout = true)).uiState.value.revenue.error)
        assertEquals(ReportError.Generic, failRevenueWith(api("SOMETHING_ELSE", 500)).uiState.value.revenue.error)
        assertEquals(ReportError.Generic, failRevenueWith(AppError.Unknown(IllegalStateException())).uiState.value.revenue.error)
    }

    @Test
    fun `retry of a card loads it again and clears its error`() {
        coEvery { getCashflow(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        coEvery { getCashflow(any()) } returns AppResult.Success(cashflowReport())
        vm.onEvent(ReportsUiEvent.OnRetry(ReportCard.Cashflow))
        assertNull(vm.uiState.value.cashflow.error)
        assertNotNull(vm.uiState.value.cashflow.data)
        coVerify(exactly = 1) { getProfitLoss(any()) }
    }

    @Test
    fun `a failed reload keeps the old figure and tells the user with a message`() = runTest {
        val vm = vm()
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(ReportsUiEvent.OnRefresh)
            assertEquals(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull(vm.uiState.value.revenue.data)
        assertNull(vm.uiState.value.revenue.error)
        assertFalse(vm.uiState.value.revenue.isLoading)
    }

    @Test
    fun `reloading with data on screen shows it as reloading`() {
        val vm = vm()
        val gate = CompletableDeferred<AppResult<RevenueReport>>()
        coEvery { getRevenue(TEST_THIS_MONTH, any(), any()) } coAnswers { gate.await() }
        vm.onEvent(ReportsUiEvent.OnRefresh)
        assertTrue(vm.uiState.value.isReloading)
        gate.complete(AppResult.Success(revenueReport()))
        assertFalse(vm.uiState.value.isReloading)
    }

    @Test
    fun `back online retries only the cards that failed`() {
        coEvery { getProfitLoss(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        coEvery { getProfitLoss(any()) } returns AppResult.Success(profitLoss())
        vm.onEvent(ReportsUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.isOnline)
        vm.onEvent(ReportsUiEvent.OnConnectivityChanged(true))
        assertTrue(vm.uiState.value.isOnline)
        assertNotNull(vm.uiState.value.profitLoss.data)
        coVerify(exactly = 1) { getCashflow(any()) }
    }

    // ---- compared with the last period

    @Test
    fun `revenue is compared with the period of the same length just before`() {
        val s = vm().uiState.value
        assertEquals(25, s.revenueChangePercent)
        coVerify(exactly = 1) { getRevenue(previousMonth, RevenueGroupBy.MONTH, PaymentFilter.ALL) }
    }

    @Test
    fun `no comparison when the previous period failed or had no revenue`() {
        coEvery { getRevenue(previousMonth, any(), any()) } returns AppResult.Failure(AppError.Network())
        assertNull(vm().uiState.value.revenueChangePercent)

        coEvery { getRevenue(previousMonth, any(), any()) } returns AppResult.Success(emptyRevenueReport())
        assertNull(vm().uiState.value.revenueChangePercent)
    }

    // ---- period

    @Test
    fun `changing the period reloads the period cards and leaves the stock card alone`() {
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Success(revenueReport())
        val vm = vm()
        vm.onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnQuick(QuickRange.Last7Days)))
        val last7 = ReportRange(VnDate(2026, 11, 20), TEST_TODAY)
        val s = vm.uiState.value
        assertEquals(last7, s.period.range)
        assertEquals(QuickRange.Last7Days, s.period.quick)
        coVerify(exactly = 1) { getRevenue(last7, RevenueGroupBy.DAY, PaymentFilter.ALL) }
        coVerify(exactly = 1) { getProfitLoss(last7) }
        coVerify(exactly = 1) { getCashflow(last7) }
        coVerify(exactly = 1) { getTop(last7, ProductRank.QUANTITY) }
        coVerify(exactly = 1) { getInventory(null, false) }
    }

    @Test
    fun `a range of 366 days is accepted`() {
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Success(revenueReport())
        val vm = vm()
        val from = TEST_TODAY.plusDays(-365)
        vm.onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnCustom(from, TEST_TODAY)))
        assertEquals(ReportRange(from, TEST_TODAY), vm.uiState.value.period.range)
        assertFalse(vm.uiState.value.period.refused)
    }

    @Test
    fun `a range over 366 days is refused on the device and the old range stays`() {
        val vm = vm()
        vm.onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnOpenPicker))
        vm.onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnCustom(TEST_TODAY.plusDays(-366), TEST_TODAY)))
        val s = vm.uiState.value
        assertTrue(s.period.refused)
        assertFalse(s.period.showPicker)
        assertEquals(TEST_THIS_MONTH, s.period.range)
        coVerify(exactly = 1) { getProfitLoss(any()) }
    }

    @Test
    fun `a range with the end before the start is refused`() {
        val vm = vm()
        vm.onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnCustom(TEST_TODAY, VnDate(2026, 11, 1))))
        assertTrue(vm.uiState.value.period.refused)
        assertEquals(TEST_THIS_MONTH, vm.uiState.value.period.range)
    }

    @Test
    fun `the range is kept in the saved state and restored`() {
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Success(revenueReport())
        val saved = SavedStateHandle()
        vm(saved = saved).onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnQuick(QuickRange.LastMonth)))
        assertEquals(TEST_LAST_MONTH, vm(saved = saved).uiState.value.period.range)
    }

    @Test
    fun `an over long range in the saved state is ignored`() {
        val saved = SavedStateHandle(mapOf(ARG_FROM to "2020-01-01", ARG_TO to "2026-11-26"))
        assertEquals(TEST_THIS_MONTH, vm(saved = saved).uiState.value.period.range)
    }

    // ---- stock card

    @Test
    fun `a stock card without products is empty and its failure is its own`() {
        coEvery { getInventory(null, any()) } returns AppResult.Failure(api("ENTITLEMENT_REQUIRED", 403))
        val s = vm().uiState.value
        assertEquals(ReportError.Entitlement, s.inventory.error)
        assertNull(s.inventory.data)
        assertNotNull(s.revenue.data)
    }
}

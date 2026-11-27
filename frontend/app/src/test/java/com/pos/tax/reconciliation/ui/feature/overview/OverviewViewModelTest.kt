package com.pos.tax.reconciliation.ui.feature.overview

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.reports.GetRevenueReportUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetProfitLossUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetTopProductsUseCase
import com.pos.tax.reconciliation.ui.feature.reports.profitLoss
import com.pos.tax.reconciliation.ui.feature.reports.revenueReport
import com.pos.tax.reconciliation.ui.feature.reports.topProduct
import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.domain.usecase.reports.GetOverviewUseCase
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetDebtSummaryUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ReportCard
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.TEST_THIS_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.TEST_TODAY
import com.pos.tax.reconciliation.ui.feature.reports.testClock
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
 * Overview tab: loads `/reports/overview` only with `report.view`, follows the period chips, keeps old figures on a
 * failed reload, maps errors by code, and lets a tap through only when the permission flags allow it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OverviewViewModelTest {

    private val getOverview = mockk<GetOverviewUseCase>()
    private val getDebt = mockk<GetDebtSummaryUseCase>()
    private val getRevenue = mockk<GetRevenueReportUseCase>()
    private val getTop = mockk<GetTopProductsUseCase>()
    private val getProfit = mockk<GetProfitLossUseCase>()
    private val today = ReportRange(TEST_TODAY, TEST_TODAY)
    private val last7 = ReportRange(TEST_TODAY.plusDays(-6), TEST_TODAY)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getOverview(any()) } returns AppResult.Success(overviewOf())
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Success(revenueReport())
        coEvery { getTop(any(), any()) } returns AppResult.Success(listOf(topProduct("a")))
        coEvery { getProfit(any()) } returns AppResult.Success(profitLoss())
        coEvery { getDebt() } returns AppResult.Success(DebtSummary(1_234_000L, 0L, 2, 0, 1, emptyList()))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun checker(vararg flags: String) = PermissionChecker().apply { update(flags.toList()) }

    private fun vm(checker: PermissionChecker = checker(Permissions.REPORT_VIEW)) =
        OverviewViewModel(testClock, checker, getOverview, getDebt, getRevenue, getTop, getProfit)

    private fun api(code: String) = AppError.Api(400, code, "message that must never be matched")

    // ---- permissions

    @Test
    fun `with report view the overview of today loads and the debt summary is not requested`() {
        val s = vm().uiState.value
        assertTrue(s.access.loaded && s.access.canViewReport)
        assertEquals(QuickRange.Last7Days, s.quick)
        assertEquals(last7, s.range)
        assertNotNull(s.overview.data)
        assertFalse(s.showDebtCard)
        coVerify(exactly = 1) { getOverview(last7) }
        coVerify(exactly = 0) { getDebt() }
    }

    @Test
    fun `without report view nothing from reports is requested and only the debt card loads`() {
        val s = vm(checker(Permissions.SALE_CREATE, Permissions.DEBT_PAY)).uiState.value
        assertFalse(s.access.canViewReport)
        assertNull(s.overview.data)
        assertTrue(s.showDebtCard)
        assertEquals(1_234_000L, s.debtTotal)
        coVerify(exactly = 0) { getOverview(any()) }
    }

    @Test
    fun `without report view and without debt pay no request is made at all`() {
        val s = vm(checker(Permissions.SALE_CREATE)).uiState.value
        assertFalse(s.showDebtCard)
        assertNull(s.debtTotal)
        coVerify(exactly = 0) { getOverview(any()) }
        coVerify(exactly = 0) { getDebt() }
    }

    @Test
    fun `a failed debt request leaves the figure unknown without touching the rest`() {
        coEvery { getDebt() } returns AppResult.Failure(AppError.Network())
        val s = vm(checker(Permissions.DEBT_PAY)).uiState.value
        assertTrue(s.showDebtCard)
        assertNull(s.debtTotal)
    }

    @Test
    fun `flags not loaded yet means no decision and no request until they arrive`() {
        val permissions = PermissionChecker()
        val vm = vm(permissions)
        vm.onEvent(OverviewUiEvent.OnScreenResumed)
        assertFalse(vm.uiState.value.access.loaded)
        coVerify(exactly = 0) { getOverview(any()) }
        coVerify(exactly = 0) { getDebt() }
        permissions.update(listOf(Permissions.REPORT_VIEW))
        assertTrue(vm.uiState.value.access.canViewReport)
        coVerify(exactly = 1) { getOverview(last7) }
    }

    @Test
    fun `with report view the daily revenue and the top products load for the period`() {
        val s = vm().uiState.value
        assertNotNull(s.trend.data)
        assertEquals(listOf("a"), s.top.data?.map { it.productId })
        coVerify(exactly = 1) { getRevenue(last7, RevenueGroupBy.DAY, PaymentFilter.ALL) }
        coVerify(exactly = 1) { getTop(last7, ProductRank.REVENUE) }
    }

    @Test
    fun `only the first five top products are kept`() {
        coEvery { getTop(any(), any()) } returns AppResult.Success(listOf("a", "b", "c", "d", "e", "f", "g").map(::topProduct))
        assertEquals(listOf("a", "b", "c", "d", "e"), vm().uiState.value.top.data?.map { it.productId })
    }

    @Test
    fun `without report view the revenue and top products are not requested`() {
        vm(checker(Permissions.DEBT_PAY))
        coVerify(exactly = 0) { getRevenue(any(), any(), any()) }
        coVerify(exactly = 0) { getTop(any(), any()) }
    }

    @Test
    fun `a failed trend or top request leaves the figures and raises no message`() = runTest {
        coEvery { getRevenue(any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        coEvery { getTop(any(), any()) } returns AppResult.Failure(AppError.Network(isTimeout = true))
        val vm = vm()
        val s = vm.uiState.value
        assertNotNull(s.overview.data)
        assertNull(s.overview.error)
        assertNull(s.trend.data)
        assertNull(s.top.data)
        vm.uiEffect.test {
            vm.onEvent(OverviewUiEvent.OnRefresh)
            expectNoEvents()
        }
    }

    @Test
    fun `choosing another period forgets the old trend and top products`() {
        val gate = CompletableDeferred<AppResult<List<com.pos.tax.reconciliation.domain.model.reports.TopProduct>>>()
        val vm = vm()
        coEvery { getTop(today, any()) } coAnswers { gate.await() }
        vm.onEvent(OverviewUiEvent.OnPeriodSelected(QuickRange.Today))
        assertNull(vm.uiState.value.top.data)
        assertTrue(vm.uiState.value.top.isLoading)
        coVerify(exactly = 1) { getRevenue(today, RevenueGroupBy.DAY, PaymentFilter.ALL) }
        gate.complete(AppResult.Success(listOf(topProduct("z"))))
        assertEquals(listOf("z"), vm.uiState.value.top.data?.map { it.productId })
    }

    // ---- period

    @Test
    fun `choosing a period forgets the old figures and loads the new range`() = runTest {
        val gate = CompletableDeferred<AppResult<Overview>>()
        val vm = vm()
        coEvery { getOverview(today) } coAnswers { gate.await() }
        vm.onEvent(OverviewUiEvent.OnPeriodSelected(QuickRange.Today))
        val loading = vm.uiState.value
        assertEquals(QuickRange.Today, loading.quick)
        assertEquals(today, loading.range)
        assertNull(loading.overview.data)
        assertTrue(loading.overview.isLoading)
        gate.complete(AppResult.Success(overviewOf(revenue = 7)))
        assertEquals(7L, vm.uiState.value.overview.data?.revenueNet)
        vm.onEvent(OverviewUiEvent.OnPeriodSelected(QuickRange.ThisMonth))
        assertEquals(TEST_THIS_MONTH, vm.uiState.value.range)
        coVerify(exactly = 1) { getOverview(TEST_THIS_MONTH) }
    }

    @Test
    fun `choosing the period already shown does not call the server again`() {
        val vm = vm()
        vm.onEvent(OverviewUiEvent.OnPeriodSelected(QuickRange.Last7Days))
        coVerify(exactly = 1) { getOverview(any()) }
    }

    // ---- independent blocks

    @Test
    fun `the period before is requested with the same bucket size and the profit report for the period`() {
        vm()
        coVerify(exactly = 1) { getRevenue(ReportPeriodRules.previous(last7), RevenueGroupBy.DAY, PaymentFilter.ALL) }
        coVerify(exactly = 1) { getProfit(last7) }
    }

    @Test
    fun `a failed block shows its own error and leaves the other blocks alone`() {
        coEvery { getProfit(any()) } returns AppResult.Failure(AppError.Network())
        val s = vm().uiState.value
        assertEquals(ReportError.Network, s.profit.error)
        assertNull(s.profit.data)
        assertNotNull(s.overview.data)
        assertNotNull(s.trend.data)
        assertNotNull(s.top.data)
    }

    @Test
    fun `a failed previous period only hides the comparison`() {
        coEvery { getRevenue(ReportPeriodRules.previous(last7), any(), any()) } returns AppResult.Failure(AppError.Network())
        val s = vm().uiState.value
        assertNotNull(s.trend.data)
        assertNull(s.prevTrend.data)
        assertNull(s.trend.error)
    }

    @Test
    fun `retrying one block loads only that block`() {
        coEvery { getTop(any(), any()) } returns AppResult.Failure(AppError.Network(isTimeout = true))
        val vm = vm()
        assertEquals(ReportError.Timeout, vm.uiState.value.top.error)
        coEvery { getTop(any(), any()) } returns AppResult.Success(listOf(topProduct("a")))
        vm.onEvent(OverviewUiEvent.OnRetryBlock(OverviewBlock.Top))
        assertNull(vm.uiState.value.top.error)
        assertNotNull(vm.uiState.value.top.data)
        coVerify(exactly = 1) { getOverview(any()) }
        coVerify(exactly = 1) { getProfit(any()) }
    }

    @Test
    fun `without report view the profit report is not requested either`() {
        vm(checker(Permissions.DEBT_PAY))
        coVerify(exactly = 0) { getProfit(any()) }
    }

    // ---- custom period

    @Test
    fun `the range dialog opens and closes`() {
        val vm = vm()
        vm.onEvent(OverviewUiEvent.OnOpenRangePicker)
        assertTrue(vm.uiState.value.showRangePicker)
        vm.onEvent(OverviewUiEvent.OnCloseRangePicker)
        assertFalse(vm.uiState.value.showRangePicker)
    }

    @Test
    fun `a custom range clears the chip, forgets old figures and loads the new range`() {
        val vm = vm()
        vm.onEvent(OverviewUiEvent.OnOpenRangePicker)
        val from = TEST_TODAY.plusDays(-20)
        val to = TEST_TODAY.plusDays(-10)
        vm.onEvent(OverviewUiEvent.OnCustomRange(from, to))
        val s = vm.uiState.value
        assertNull(s.quick)
        assertEquals(ReportRange(from, to), s.range)
        assertFalse(s.showRangePicker)
        coVerify(exactly = 1) { getOverview(ReportRange(from, to)) }
        coVerify(exactly = 1) { getProfit(ReportRange(from, to)) }
    }

    @Test
    fun `a custom range equal to a chip selects that chip`() {
        val vm = vm()
        vm.onEvent(OverviewUiEvent.OnCustomRange(TEST_TODAY, TEST_TODAY))
        assertEquals(QuickRange.Today, vm.uiState.value.quick)
    }

    @Test
    fun `a custom range in the future or out of order is ignored and the dialog closes`() {
        val vm = vm()
        vm.onEvent(OverviewUiEvent.OnOpenRangePicker)
        vm.onEvent(OverviewUiEvent.OnCustomRange(TEST_TODAY, TEST_TODAY.plusDays(2)))
        assertEquals(QuickRange.Last7Days, vm.uiState.value.quick)
        assertFalse(vm.uiState.value.showRangePicker)
        vm.onEvent(OverviewUiEvent.OnCustomRange(TEST_TODAY, TEST_TODAY.plusDays(-3)))
        assertEquals(last7, vm.uiState.value.range)
        coVerify(exactly = 1) { getOverview(any()) }
    }

    @Test
    fun `a chip after a custom range goes back to the quick range`() {
        val vm = vm()
        vm.onEvent(OverviewUiEvent.OnCustomRange(TEST_TODAY.plusDays(-20), TEST_TODAY.plusDays(-10)))
        vm.onEvent(OverviewUiEvent.OnPeriodSelected(QuickRange.Last7Days))
        assertEquals(QuickRange.Last7Days, vm.uiState.value.quick)
        assertEquals(last7, vm.uiState.value.range)
    }

    // ---- errors and retry

    @Test
    fun `network and timeout errors become the matching error and no figures`() {
        coEvery { getOverview(any()) } returns AppResult.Failure(AppError.Network())
        assertEquals(ReportError.Network, vm().uiState.value.overview.error)
        coEvery { getOverview(any()) } returns AppResult.Failure(AppError.Network(isTimeout = true))
        assertEquals(ReportError.Timeout, vm().uiState.value.overview.error)
    }

    @Test
    fun `errors are mapped by code never by message`() {
        coEvery { getOverview(any()) } returns AppResult.Failure(api("ENTITLEMENT_REQUIRED"))
        assertEquals(ReportError.Entitlement, vm().uiState.value.overview.error)
        coEvery { getOverview(any()) } returns AppResult.Failure(api("PERMISSION_DENIED"))
        assertEquals(ReportError.Permission, vm().uiState.value.overview.error)
        coEvery { getOverview(any()) } returns AppResult.Failure(api("SOMETHING_ELSE"))
        assertEquals(ReportError.Generic, vm().uiState.value.overview.error)
    }

    @Test
    fun `retry after an error loads again and shows the figures`() {
        coEvery { getOverview(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertNotNull(vm.uiState.value.overview.error)
        coEvery { getOverview(any()) } returns AppResult.Success(overviewOf(revenue = 42))
        vm.onEvent(OverviewUiEvent.OnRetry)
        assertNull(vm.uiState.value.overview.error)
        assertEquals(42L, vm.uiState.value.overview.data?.revenueNet)
    }

    @Test
    fun `a period with no orders still shows the figures and no error`() {
        coEvery { getOverview(any()) } returns AppResult.Success(overviewOf(revenue = 0, prevRevenue = 0, orders = 0))
        val s = vm().uiState.value
        assertNull(s.overview.error)
        assertEquals(0L, s.overview.data?.revenueNet)
    }

    @Test
    fun `a failed reload keeps the old figures and tells the user once`() = runTest {
        val vm = vm()
        coEvery { getOverview(any()) } returns AppResult.Failure(AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(OverviewUiEvent.OnRefresh)
            assertEquals(OverviewUiEffect.ShowRefreshFailed, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull(vm.uiState.value.overview.data)
        assertNull(vm.uiState.value.overview.error)
    }

    // ---- refresh triggers

    @Test
    fun `coming back to the tab reloads but not while a load is still running`() {
        val gate = CompletableDeferred<AppResult<Overview>>()
        val vm = vm()
        vm.onEvent(OverviewUiEvent.OnScreenResumed)
        coVerify(exactly = 2) { getOverview(last7) }
        coEvery { getOverview(any()) } coAnswers { gate.await() }
        vm.onEvent(OverviewUiEvent.OnRefresh)
        vm.onEvent(OverviewUiEvent.OnScreenResumed)
        coVerify(exactly = 3) { getOverview(last7) }
        gate.complete(AppResult.Success(overviewOf()))
    }

    @Test
    fun `the network coming back reloads once`() {
        val vm = vm()
        vm.onEvent(OverviewUiEvent.OnConnectivityChanged(true))
        coVerify(exactly = 1) { getOverview(any()) }
        vm.onEvent(OverviewUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.isOnline)
        vm.onEvent(OverviewUiEvent.OnConnectivityChanged(true))
        assertTrue(vm.uiState.value.isOnline)
        coVerify(exactly = 2) { getOverview(any()) }
    }

    // ---- taps

    @Test
    fun `tapping a figure card sends its report and the period in force`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            val target = OverviewTarget.Report(ReportCard.Cashflow, today)
            vm.onEvent(OverviewUiEvent.OnOpen(target))
            assertEquals(OverviewUiEffect.Navigate(target), awaitItem())
        }
    }

    @Test
    fun `the plan state never blocks the way out`() = runTest {
        val permissions = checker(Permissions.REPORT_VIEW)
        val vm = vm(permissions)
        permissions.setSubscriptionReadOnly(true)
        vm.uiEffect.test {
            vm.onEvent(OverviewUiEvent.OnOpen(OverviewTarget.Products))
            assertEquals(OverviewUiEffect.Navigate(OverviewTarget.Products), awaitItem())
        }
    }
}

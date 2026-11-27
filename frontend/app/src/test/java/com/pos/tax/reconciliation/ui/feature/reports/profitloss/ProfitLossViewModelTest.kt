package com.pos.tax.reconciliation.ui.feature.reports.profitloss

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.usecase.reports.GetProfitLossUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ARG_FROM
import com.pos.tax.reconciliation.ui.feature.reports.ARG_TO
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.ReportMessage
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEffect
import com.pos.tax.reconciliation.ui.feature.reports.TEST_LAST_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.TEST_THIS_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.profitLoss
import com.pos.tax.reconciliation.ui.feature.reports.reportChecker
import com.pos.tax.reconciliation.ui.feature.reports.testClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Profit and loss sub screen: the period from the arguments, its own errors, no request without report.view. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfitLossViewModelTest {

    private val getProfitLoss = mockk<GetProfitLossUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getProfitLoss(any()) } returns AppResult.Success(profitLoss())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(saved: SavedStateHandle = SavedStateHandle(), flags: List<String> = listOf(Permissions.REPORT_VIEW)) =
        ProfitLossViewModel(saved, testClock, reportChecker(flags), getProfitLoss)

    @Test
    fun `it loads the lines for the period of the arguments`() {
        val saved = SavedStateHandle(mapOf(ARG_FROM to "2026-10-01", ARG_TO to "2026-10-31"))
        val s = vm(saved).uiState.value
        assertEquals(TEST_LAST_MONTH, s.period.range)
        assertEquals(335_000L, s.profitLoss.data?.netProfit)
        coVerify(exactly = 1) { getProfitLoss(TEST_LAST_MONTH) }
    }

    @Test
    fun `without arguments it falls back to this month`() {
        assertEquals(TEST_THIS_MONTH, vm().uiState.value.period.range)
    }

    @Test
    fun `without report view nothing is requested`() {
        assertTrue(vm(flags = listOf(Permissions.SALE_CREATE)).uiState.value.access.noPermission)
        coVerify(exactly = 0) { getProfitLoss(any()) }
    }

    @Test
    fun `changing the period reloads`() {
        val vm = vm()
        vm.onEvent(ProfitLossUiEvent.OnPeriod(PeriodEvent.OnQuick(QuickRange.LastMonth)))
        assertEquals(TEST_LAST_MONTH, vm.uiState.value.period.range)
        coVerify(exactly = 1) { getProfitLoss(TEST_LAST_MONTH) }
    }

    @Test
    fun `an entitlement error is blocking and retry loads again`() {
        coEvery { getProfitLoss(any()) } returns AppResult.Failure(AppError.Api(403, "ENTITLEMENT_REQUIRED", "x"))
        val vm = vm()
        assertEquals(ReportError.Entitlement, vm.uiState.value.profitLoss.error)

        coEvery { getProfitLoss(any()) } returns AppResult.Success(profitLoss())
        vm.onEvent(ProfitLossUiEvent.OnRetry)
        assertNull(vm.uiState.value.profitLoss.error)
        assertNotNull(vm.uiState.value.profitLoss.data)
    }

    @Test
    fun `a failed reload keeps the lines and tells the user`() = runTest {
        val vm = vm()
        coEvery { getProfitLoss(any()) } returns AppResult.Failure(AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(ProfitLossUiEvent.OnRetry)
            assertEquals(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed), awaitItem())
        }
        assertNotNull(vm.uiState.value.profitLoss.data)
    }

    @Test
    fun `back online retries a failed load`() {
        coEvery { getProfitLoss(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        coEvery { getProfitLoss(any()) } returns AppResult.Success(profitLoss())
        vm.onEvent(ProfitLossUiEvent.OnConnectivityChanged(false))
        vm.onEvent(ProfitLossUiEvent.OnConnectivityChanged(true))
        assertNotNull(vm.uiState.value.profitLoss.data)
    }
}

package com.pos.tax.reconciliation.ui.feature.reports.cashflow

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.usecase.reports.GetCashflowReportUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ARG_FROM
import com.pos.tax.reconciliation.ui.feature.reports.ARG_TO
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.TEST_LAST_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.TEST_THIS_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.cashflowReport
import com.pos.tax.reconciliation.ui.feature.reports.reportChecker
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Cash flow sub screen: the period from the arguments, reload on a new period, errors by kind. */
@OptIn(ExperimentalCoroutinesApi::class)
class CashflowViewModelTest {

    private val getCashflow = mockk<GetCashflowReportUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getCashflow(any()) } returns AppResult.Success(cashflowReport())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(saved: SavedStateHandle = SavedStateHandle(), flags: List<String> = listOf(Permissions.REPORT_VIEW)) =
        CashflowViewModel(saved, testClock, reportChecker(flags), getCashflow)

    @Test
    fun `it loads the cash flow for the period of the arguments`() {
        val saved = SavedStateHandle(mapOf(ARG_FROM to "2026-10-01", ARG_TO to "2026-10-31"))
        val s = vm(saved).uiState.value
        assertEquals(TEST_LAST_MONTH, s.period.range)
        assertEquals(500_000L, s.cashflow.data?.totalReceived)
        coVerify(exactly = 1) { getCashflow(TEST_LAST_MONTH) }
    }

    @Test
    fun `without report view nothing is requested`() {
        assertTrue(vm(flags = listOf(Permissions.SALE_CREATE)).uiState.value.access.noPermission)
        coVerify(exactly = 0) { getCashflow(any()) }
    }

    @Test
    fun `changing the period reloads`() {
        val vm = vm()
        assertEquals(TEST_THIS_MONTH, vm.uiState.value.period.range)
        vm.onEvent(CashflowUiEvent.OnPeriod(PeriodEvent.OnQuick(QuickRange.LastMonth)))
        coVerify(exactly = 1) { getCashflow(TEST_LAST_MONTH) }
    }

    @Test
    fun `a failure is a blocking error and retry loads again`() {
        coEvery { getCashflow(any()) } returns AppResult.Failure(AppError.Network(isTimeout = true))
        val vm = vm()
        assertEquals(ReportError.Timeout, vm.uiState.value.cashflow.error)
        assertNull(vm.uiState.value.cashflow.data)

        coEvery { getCashflow(any()) } returns AppResult.Success(cashflowReport())
        vm.onEvent(CashflowUiEvent.OnRetry)
        assertNotNull(vm.uiState.value.cashflow.data)
    }

    @Test
    fun `back online retries a failed load`() {
        coEvery { getCashflow(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        coEvery { getCashflow(any()) } returns AppResult.Success(cashflowReport())
        vm.onEvent(CashflowUiEvent.OnConnectivityChanged(false))
        vm.onEvent(CashflowUiEvent.OnConnectivityChanged(true))
        assertNotNull(vm.uiState.value.cashflow.data)
    }
}

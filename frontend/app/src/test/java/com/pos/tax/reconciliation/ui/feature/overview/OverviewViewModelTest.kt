package com.pos.tax.reconciliation.ui.feature.overview

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetDebtSummaryUseCase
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** QA M7-OBS-08: thẻ Nợ NCC ở Tổng quan lấy từ tổng còn nợ, chỉ với người có debt.pay. */
@OptIn(ExperimentalCoroutinesApi::class)
class OverviewViewModelTest {

    private val getSummary = mockk<GetDebtSummaryUseCase>()
    private val permissions = PermissionChecker()
    private val summary = DebtSummary(1_234_000L, 0L, 2, 0, 1, emptyList())

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm() = OverviewViewModel(permissions, getSummary)

    @Test
    fun `co quyen debt pay thi the no NCC hien tong con no`() = runTest {
        permissions.update(listOf(Permissions.DEBT_PAY))
        coEvery { getSummary() } returns AppResult.Success(summary)
        val vm = newVm()
        vm.uiState.test {
            awaitItem()
            vm.onEvent(OverviewUiEvent.OnScreenResumed)
            var s = awaitItem()
            if (s.debt == "—") s = awaitItem()
            assertTrue(s.showDebt)
            assertEquals("1.234.000 đ", s.debt)
        }
    }

    @Test
    fun `khong co quyen thi an the va khong goi may chu`() {
        permissions.update(listOf(Permissions.SALE_CREATE))
        val vm = newVm()
        vm.onEvent(OverviewUiEvent.OnScreenResumed)
        assertFalse(vm.uiState.value.showDebt)
        coVerify(exactly = 0) { getSummary() }
    }

    @Test
    fun `loi tai tong no chi dat gach ngang va giu nguyen cac the khac`() {
        permissions.update(listOf(Permissions.DEBT_PAY))
        coEvery { getSummary() } returns AppResult.Failure(AppError.Network())
        val vm = newVm()
        val before = vm.uiState.value
        vm.onEvent(OverviewUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertTrue(s.showDebt)
        assertEquals("—", s.debt)
        assertEquals(before.revenue, s.revenue)
    }

    @Test
    fun `quyen chua nap thi cho loaded roi moi tai the no NCC`() {
        coEvery { getSummary() } returns AppResult.Success(summary)
        val vm = newVm()
        vm.onEvent(OverviewUiEvent.OnScreenResumed)
        assertFalse(vm.uiState.value.showDebt)
        coVerify(exactly = 0) { getSummary() }
        permissions.update(listOf(Permissions.DEBT_PAY))
        assertTrue(vm.uiState.value.showDebt)
        assertEquals("1.234.000 đ", vm.uiState.value.debt)
    }
}

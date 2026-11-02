package com.pos.tax.reconciliation.ui.feature.more

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.local.datastore.ThemePreferences
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.LogoutUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetStoreUseCase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Menu Thêm: mỗi dòng điều hướng gửi đúng một hiệu ứng điều hướng (Sổ nợ NCC thêm theo yêu cầu QA M7-BUG-01). */
@OptIn(ExperimentalCoroutinesApi::class)
class MoreMenuViewModelTest {

    private val getCurrentUser = mockk<GetCurrentUserUseCase>()
    private val getStore = mockk<GetStoreUseCase>()
    private val logout = mockk<LogoutUseCase>(relaxed = true)
    private val themePreferences = mockk<ThemePreferences>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getCurrentUser() } returns AppResult.Failure(AppError.Network())
        coEvery { getStore() } returns AppResult.Failure(AppError.Network())
        every { themePreferences.darkModeFlow } returns flowOf(null)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = MoreMenuViewModel(getCurrentUser, getStore, logout, themePreferences)

    @Test
    fun `so no nha cung cap gui hieu ung dieu huong rieng`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(MoreMenuUiEvent.OnNavigateToSupplierDebts)
            assertEquals(MoreMenuUiEffect.NavigateToSupplierDebts, awaitItem())
        }
    }

    @Test
    fun `so no nha cung cap khac muc nha cung cap`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(MoreMenuUiEvent.OnNavigateToSuppliers)
            assertEquals(MoreMenuUiEffect.NavigateToSuppliers, awaitItem())
            vm.onEvent(MoreMenuUiEvent.OnNavigateToSupplierDebts)
            assertEquals(MoreMenuUiEffect.NavigateToSupplierDebts, awaitItem())
        }
    }

    // ---- M9: nhóm "Thu chi & Sổ quỹ" (mỗi hàng phải gắn điều hướng thật, bài học M7-BUG-01) ----

    @Test
    fun `nut nhanh Chi tien va Thu tien mo form dung loai`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(MoreMenuUiEvent.OnNavigateToExpenseForm(com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType.EXPENSE))
            assertEquals(
                MoreMenuUiEffect.NavigateToExpenseForm(com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType.EXPENSE), awaitItem()
            )
            vm.onEvent(MoreMenuUiEvent.OnNavigateToExpenseForm(com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType.OTHER_INCOME))
            assertEquals(
                MoreMenuUiEffect.NavigateToExpenseForm(com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType.OTHER_INCOME), awaitItem()
            )
        }
    }

    @Test
    fun `phieu thu chi bao cao so quy va danh muc moi hang mot hieu ung rieng`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(MoreMenuUiEvent.OnNavigateToExpenseList)
            assertEquals(MoreMenuUiEffect.NavigateToExpenseList, awaitItem())
            vm.onEvent(MoreMenuUiEvent.OnNavigateToCashbookReport)
            assertEquals(MoreMenuUiEffect.NavigateToCashbookReport, awaitItem())
            vm.onEvent(MoreMenuUiEvent.OnNavigateToExpenseCategories)
            assertEquals(MoreMenuUiEffect.NavigateToExpenseCategories, awaitItem())
        }
    }

    @Test
    fun `can_view_balances do may chu tra duoc dua vao trang thai menu, khong suy tu vai tro`() {
        val profile = com.pos.tax.reconciliation.domain.model.auth.UserProfile(
            id = "u", storeId = "s", fullName = "A", username = "a", role = com.pos.tax.reconciliation.domain.model.UserRole.MANAGER,
            status = "ACTIVE", permissions = setOf("cashbook.write"), canViewBalances = true
        )
        coEvery { getCurrentUser() } returns AppResult.Success(profile)
        assertEquals(true, vm().uiState.value.canViewBalances)
        coEvery { getCurrentUser() } returns AppResult.Success(profile.copy(canViewBalances = false))
        assertEquals(false, vm().uiState.value.canViewBalances)
    }

    @Test
    fun `phu de danh muc theo quyen quan ly`() {
        assertEquals(com.pos.tax.reconciliation.R.string.m9_more_categories_desc, categoriesDescRes(true))
        assertEquals(com.pos.tax.reconciliation.R.string.m9_more_categories_desc_view, categoriesDescRes(false))
    }

    @Test
    fun `can_manage_expense_categories do may chu tra vao trang thai menu`() {
        val profile = com.pos.tax.reconciliation.domain.model.auth.UserProfile(
            id = "u", storeId = "s", fullName = "A", username = "a", role = com.pos.tax.reconciliation.domain.model.UserRole.STAFF,
            status = "ACTIVE", permissions = setOf("cashbook.write"), canManageExpenseCategories = false
        )
        coEvery { getCurrentUser() } returns AppResult.Success(profile)
        assertEquals(false, vm().uiState.value.canManageExpenseCategories)
        coEvery { getCurrentUser() } returns AppResult.Success(profile.copy(canManageExpenseCategories = true))
        assertEquals(true, vm().uiState.value.canManageExpenseCategories)
    }
}

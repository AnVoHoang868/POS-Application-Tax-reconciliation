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
}

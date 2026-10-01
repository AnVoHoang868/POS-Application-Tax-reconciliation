package com.pos.tax.reconciliation.ui.feature.account

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountDeleteResult
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.usecase.account.AdjustAccountBalanceUseCase
import com.pos.tax.reconciliation.domain.usecase.account.CloseAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.account.CreateAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountSummaryUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.account.UpdateAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val getCurrentUserUseCase: GetCurrentUserUseCase = mockk()
    private val getAccountsUseCase: GetAccountsUseCase = mockk()
    private val getAccountSummaryUseCase: GetAccountSummaryUseCase = mockk()
    private val createAccountUseCase: CreateAccountUseCase = mockk()
    private val updateAccountUseCase: UpdateAccountUseCase = mockk()
    private val adjustAccountBalanceUseCase: AdjustAccountBalanceUseCase = mockk()
    private val closeAccountUseCase: CloseAccountUseCase = mockk()

    private val dummyUser = UserProfile(
        id = "1",
        username = "admin_user",
        fullName = "Nguyen Van Admin",
        phoneNumber = "0987654321",
        email = "admin@example.com",
        role = UserRole.ADMIN,
        storeId = "100",
        status = "ACTIVE"
    )

    private val dummyAccount = Account(
        id = 1L,
        storeId = 100L,
        name = "Két quầy 1",
        accountType = AccountType.CASH,
        accountNumber = null,
        bankName = null,
        branch = null,
        accountHolderName = null,
        initialBalance = 1_000_000L,
        currentBalance = 3_500_000L,
        currency = "VND",
        isDefault = true,
        status = AccountStatus.ACTIVE,
        description = null,
        createdAt = "2026-10-01T08:00:00Z",
        updatedAt = null
    )

    private val dummySummary = AccountSummary(
        totalBalance = 3_500_000L,
        cashBalance = 3_500_000L,
        bankBalance = 0L,
        eWalletBalance = 0L,
        totalAccounts = 1,
        accounts = listOf(dummyAccount)
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        coEvery { getCurrentUserUseCase() } returns AppResult.Success(dummyUser)
        coEvery { getAccountSummaryUseCase() } returns AppResult.Success(dummySummary)
        coEvery { getAccountsUseCase(any(), any()) } returns AppResult.Success(listOf(dummyAccount))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): AccountViewModel {
        return AccountViewModel(
            getCurrentUserUseCase = getCurrentUserUseCase,
            getAccountsUseCase = getAccountsUseCase,
            getAccountSummaryUseCase = getAccountSummaryUseCase,
            createAccountUseCase = createAccountUseCase,
            updateAccountUseCase = updateAccountUseCase,
            adjustAccountBalanceUseCase = adjustAccountBalanceUseCase,
            closeAccountUseCase = closeAccountUseCase
        )
    }

    @Test
    fun `init should load user profile, account summary, and account list`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(UserRole.ADMIN, state.currentUserRole)
        assertEquals(dummySummary, state.summary)
        assertEquals(1, state.accounts.size)
        assertFalse(state.isLoading)
    }

    @Test
    fun `OnRefresh event should trigger data reload`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onEvent(AccountUiEvent.OnRefresh)
        advanceUntilIdle()

        coVerify(atLeast = 2) { getAccountSummaryUseCase() }
        coVerify(atLeast = 2) { getAccountsUseCase(any(), any()) }
    }

    @Test
    fun `OnFilterTypeSelected should update selected type and reload accounts`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onEvent(AccountUiEvent.OnFilterTypeSelected(AccountType.BANK))
        advanceUntilIdle()

        assertEquals(AccountType.BANK, viewModel.uiState.value.selectedTypeFilter)
        coVerify { getAccountsUseCase(accountType = AccountType.BANK, status = AccountStatus.ACTIVE) }
    }

    @Test
    fun `default account loading should query with ACTIVE status`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(AccountStatus.ACTIVE, viewModel.uiState.value.selectedStatusFilter)
        coVerify { getAccountsUseCase(accountType = null, status = AccountStatus.ACTIVE) }
    }

    @Test
    fun `OnOpenCreateDialog should reset form fields and open dialog`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onEvent(AccountUiEvent.OnOpenCreateDialog)

        val state = viewModel.uiState.value
        assertTrue(state.showCreateEditDialog)
        assertNull(state.editingAccountId)
        assertEquals("", state.formName)
        assertEquals("0", state.formInitialBalance)
    }

    @Test
    fun `OnSubmitForm should set error if formName is empty`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onEvent(AccountUiEvent.OnOpenCreateDialog)
        viewModel.onEvent(AccountUiEvent.OnFormNameChanged("   "))
        viewModel.onEvent(AccountUiEvent.OnSubmitForm)

        val state = viewModel.uiState.value
        assertNotNull(state.formNameError)
        assertEquals("Vui lòng nhập tên tài khoản", state.formNameError)
        coVerify(exactly = 0) { createAccountUseCase(any()) }
    }

    @Test
    fun `OnSubmitForm should set error if formInitialBalance is negative`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onEvent(AccountUiEvent.OnOpenCreateDialog)
        viewModel.onEvent(AccountUiEvent.OnFormNameChanged("Két mới"))
        viewModel.onEvent(AccountUiEvent.OnFormInitialBalanceChanged("-100"))
        viewModel.onEvent(AccountUiEvent.OnSubmitForm)

        val state = viewModel.uiState.value
        assertNotNull(state.formInitialBalanceError)
        assertEquals("Số dư ban đầu không hợp lệ", state.formInitialBalanceError)
        coVerify(exactly = 0) { createAccountUseCase(any()) }
    }

    @Test
    fun `OnSubmitForm create success should call createAccountUseCase, close dialog and show toast`() = runTest {
        coEvery { createAccountUseCase(any()) } returns AppResult.Success(dummyAccount)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.uiEffect.test {
            viewModel.onEvent(AccountUiEvent.OnOpenCreateDialog)
            viewModel.onEvent(AccountUiEvent.OnFormNameChanged("Két phụ"))
            viewModel.onEvent(AccountUiEvent.OnFormInitialBalanceChanged("500000"))
            viewModel.onEvent(AccountUiEvent.OnSubmitForm)
            advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is AccountUiEffect.ShowToast)
            assertEquals("Tạo tài khoản mới thành công", (effect as AccountUiEffect.ShowToast).message)

            assertFalse(viewModel.uiState.value.showCreateEditDialog)
            coVerify(exactly = 1) { createAccountUseCase(any()) }
        }
    }

    @Test
    fun `OnOpenEditDialog and OnSubmitForm update success should call updateAccountUseCase`() = runTest {
        coEvery { updateAccountUseCase(1L, any()) } returns AppResult.Success(dummyAccount.copy(name = "Két quầy 1 Sửa"))

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.uiEffect.test {
            viewModel.onEvent(AccountUiEvent.OnOpenEditDialog(dummyAccount))
            assertEquals(1L, viewModel.uiState.value.editingAccountId)
            assertEquals("Két quầy 1", viewModel.uiState.value.formName)

            viewModel.onEvent(AccountUiEvent.OnFormNameChanged("Két quầy 1 Sửa"))
            viewModel.onEvent(AccountUiEvent.OnSubmitForm)
            advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is AccountUiEffect.ShowToast)
            assertEquals("Cập nhật tài khoản thành công", (effect as AccountUiEffect.ShowToast).message)

            assertFalse(viewModel.uiState.value.showCreateEditDialog)
            coVerify(exactly = 1) { updateAccountUseCase(1L, any()) }
        }
    }

    @Test
    fun `OnSubmitAdjust should validate reason length and adjusted balance`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onEvent(AccountUiEvent.OnOpenAdjustDialog(dummyAccount))
        viewModel.onEvent(AccountUiEvent.OnAdjustBalanceChanged("-500"))
        viewModel.onEvent(AccountUiEvent.OnSubmitAdjust)

        assertEquals("Số dư điều chỉnh không hợp lệ", viewModel.uiState.value.adjustBalanceError)

        viewModel.onEvent(AccountUiEvent.OnAdjustBalanceChanged("3000000"))
        viewModel.onEvent(AccountUiEvent.OnAdjustReasonChanged("ok"))
        viewModel.onEvent(AccountUiEvent.OnSubmitAdjust)

        assertEquals("Vui lòng nhập lý do điều chỉnh (tối thiểu 3 ký tự)", viewModel.uiState.value.adjustReasonError)
        coVerify(exactly = 0) { adjustAccountBalanceUseCase(any(), any()) }
    }

    @Test
    fun `OnSubmitAdjust success should call adjustAccountBalanceUseCase and show toast`() = runTest {
        coEvery { adjustAccountBalanceUseCase(1L, any()) } returns AppResult.Success(dummyAccount.copy(currentBalance = 3_000_000L))

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.uiEffect.test {
            viewModel.onEvent(AccountUiEvent.OnOpenAdjustDialog(dummyAccount))
            viewModel.onEvent(AccountUiEvent.OnAdjustBalanceChanged("3000000"))
            viewModel.onEvent(AccountUiEvent.OnAdjustReasonChanged("Kiểm đếm tiền mặt cuối ngày"))
            viewModel.onEvent(AccountUiEvent.OnSubmitAdjust)
            advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is AccountUiEffect.ShowToast)
            assertEquals("Cân đối số dư quỹ thành công", (effect as AccountUiEffect.ShowToast).message)

            assertFalse(viewModel.uiState.value.showAdjustDialog)
            coVerify(exactly = 1) { adjustAccountBalanceUseCase(1L, any()) }
        }
    }

    @Test
    fun `OnConfirmCloseAccount should call closeAccountUseCase and show toast`() = runTest {
        val deleteResult = AccountDeleteResult(
            message = "Đã đóng tài khoản 'Két quầy 1' thành công.",
            accountId = 1L,
            status = "CLOSED"
        )
        coEvery { closeAccountUseCase(1L) } returns AppResult.Success(deleteResult)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.uiEffect.test {
            viewModel.onEvent(AccountUiEvent.OnOpenCloseConfirmDialog(dummyAccount))
            assertTrue(viewModel.uiState.value.showCloseConfirmDialog)

            viewModel.onEvent(AccountUiEvent.OnConfirmCloseAccount)
            advanceUntilIdle()

            val effect = awaitItem()
            assertTrue(effect is AccountUiEffect.ShowToast)
            assertEquals("Đã đóng tài khoản 'Két quầy 1' thành công.", (effect as AccountUiEffect.ShowToast).message)

            assertFalse(viewModel.uiState.value.showCloseConfirmDialog)
            coVerify(exactly = 1) { closeAccountUseCase(1L) }
        }
    }

    @Test
    fun `OnToggleBalanceVisibility should toggle isBalanceHidden state`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isBalanceHidden)

        viewModel.onEvent(AccountUiEvent.OnToggleBalanceVisibility)
        assertTrue(viewModel.uiState.value.isBalanceHidden)

        viewModel.onEvent(AccountUiEvent.OnToggleBalanceVisibility)
        assertFalse(viewModel.uiState.value.isBalanceHidden)
    }
}

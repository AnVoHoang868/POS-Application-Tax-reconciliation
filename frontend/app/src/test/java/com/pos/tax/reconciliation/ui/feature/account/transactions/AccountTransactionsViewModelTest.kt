package com.pos.tax.reconciliation.ui.feature.account.transactions

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.domain.model.account.AccountTransactionPage
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountByIdUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountTransactionsUseCase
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountTransactionsViewModelTest {

    private val getTransactions = mockk<GetAccountTransactionsUseCase>()
    private val getAccountById = mockk<GetAccountByIdUseCase>()
    private val savedStateHandle = SavedStateHandle(mapOf(AccountTransactionsViewModel.ARG_ACCOUNT_ID to "acc-1"))

    private val sampleAccount = Account(
        id = "acc-1", storeId = "s-1", name = "Két quầy", accountType = AccountType.CASH,
        bankCode = null, bankName = null, accountNumber = null, accountHolderName = null,
        branch = null, initialBalance = 1_000_000L, currentBalance = 950_000L,
        allowNegative = false, currency = "VND", isDefault = true, status = AccountStatus.ACTIVE,
        createdAt = "2026-10-06T10:00:00Z", updatedAt = null
    )

    private fun txn(id: String, amount: Long, balanceAfter: Long) = AccountTransaction(
        id = id, accountId = "acc-1", txnType = "ADJUSTMENT", signedAmount = amount,
        balanceAfter = balanceAfter, note = "Kiểm kê", occurredAt = "2026-10-06T10:00:00Z"
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getAccountById("acc-1") } returns AppResult.Success(sampleAccount)
        coEvery { getTransactions("acc-1", null) } returns AppResult.Success(
            AccountTransactionPage(items = listOf(txn("tx-1", -50_000, 950_000)), nextCursor = "cur-1")
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun createVm(): AccountTransactionsViewModel =
        AccountTransactionsViewModel(
            savedStateHandle, getTransactions, getAccountById,
            PermissionChecker().apply { update(emptyList(), canViewBalances = true) }
        )

    @Test
    fun `khoi tao tai thong tin tai khoan va danh sach giao dich ban dau`() = runTest {
        val vm = createVm()
        val state = vm.uiState.value

        assertEquals("Két quầy", state.accountName)
        assertEquals(950_000L, state.currentBalance)
        assertEquals(1, state.items.size)
        assertEquals("cur-1", state.nextCursor)
        assertTrue(state.canLoadMore)
        assertFalse(state.isLoading)
    }

    @Test
    fun `OnLoadMore nap them trang giao dich tiep theo bang cursor`() = runTest {
        coEvery { getTransactions("acc-1", "cur-1") } returns AppResult.Success(
            AccountTransactionPage(items = listOf(txn("tx-2", 1_000_000, 1_000_000)), nextCursor = null)
        )

        val vm = createVm()
        vm.onEvent(AccountTransactionsUiEvent.OnLoadMore)

        val state = vm.uiState.value
        assertEquals(2, state.items.size)
        assertEquals(listOf("tx-1", "tx-2"), state.items.map { it.id })
        assertNull(state.nextCursor)
        assertFalse(state.canLoadMore)
    }

    @Test
    fun `OnRefresh lam moi danh sach giao dich`() = runTest {
        val vm = createVm()

        coEvery { getTransactions("acc-1", null) } returns AppResult.Success(
            AccountTransactionPage(items = listOf(txn("tx-fresh", 200_000, 1_150_000)), nextCursor = null)
        )

        vm.onEvent(AccountTransactionsUiEvent.OnRefresh)

        val state = vm.uiState.value
        assertEquals(1, state.items.size)
        assertEquals("tx-fresh", state.items.first().id)
    }

    @Test
    fun `loi khi tai giao dich thi cap nhat errorMessage`() = runTest {
        coEvery { getTransactions("acc-1", null) } returns AppResult.Failure(AppError.Network("Lỗi mạng"))

        val vm = createVm()

        assertEquals("Lỗi mạng", vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `nguoi khong co can_view_balances thi khong goi API va hien khong co quyen`() = runTest {
        val vm = AccountTransactionsViewModel(
            savedStateHandle, getTransactions, getAccountById,
            PermissionChecker().apply { update(listOf("cashbook.write"), canViewBalances = false) }
        )

        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getTransactions(any(), any()) }
        coVerify(exactly = 0) { getAccountById(any()) }
        vm.onEvent(AccountTransactionsUiEvent.OnRefresh)
        coVerify(exactly = 0) { getTransactions(any(), any()) }
    }

    @Test
    fun `co can_view_balances ve sau thi bo khong quyen va tai giao dich`() = runTest {
        val checker = PermissionChecker().apply { update(listOf("cashbook.write"), canViewBalances = false) }
        val vm = AccountTransactionsViewModel(savedStateHandle, getTransactions, getAccountById, checker)
        assertTrue(vm.uiState.value.noPermission)
        checker.update(listOf("cashbook.write"), canViewBalances = true)
        assertFalse(vm.uiState.value.noPermission)
        coVerify(exactly = 1) { getTransactions(any(), any()) }
        checker.update(listOf("cashbook.write"), canViewBalances = false)
        assertTrue(vm.uiState.value.noPermission)
        assertTrue(vm.uiState.value.items.isEmpty())
    }
}

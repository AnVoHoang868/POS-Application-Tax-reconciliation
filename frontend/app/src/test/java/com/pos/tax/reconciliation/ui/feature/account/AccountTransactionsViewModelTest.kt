package com.pos.tax.reconciliation.ui.feature.account

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.domain.model.account.AccountTransactionPage
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountByIdUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountTransactionsUseCase
import com.pos.tax.reconciliation.ui.feature.account.transactions.AccountTransactionsUiEvent
import com.pos.tax.reconciliation.ui.feature.account.transactions.AccountTransactionsViewModel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Phủ màn lịch sử giao dịch của tài khoản: tải, phân trang theo cursor, lỗi. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountTransactionsViewModelTest {

    private val getTx = mockk<GetAccountTransactionsUseCase>()
    private val getAccount = mockk<GetAccountByIdUseCase>()

    private fun tx(id: String, amount: Long = 100) = AccountTransaction(
        id = id, accountId = "a1", txnType = "ADJUSTMENT", signedAmount = amount,
        balanceAfter = 500, note = null, occurredAt = "2026-10-01T00:00:00Z"
    )

    private val account = Account(
        id = "a1", storeId = "s1", name = "Tiền mặt", accountType = AccountType.CASH,
        bankName = null, accountNumber = null, accountHolderName = null, branch = null,
        initialBalance = 0, currentBalance = 500, currency = "VND", isDefault = true,
        status = AccountStatus.ACTIVE, createdAt = "t", updatedAt = null
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getAccount("a1") } returns AppResult.Success(account)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = AccountTransactionsViewModel(SavedStateHandle(mapOf("accountId" to "a1")), getTx, getAccount, viewerChecker())

    private fun viewerChecker() = PermissionChecker().apply { update(emptyList(), canViewBalances = true) }

    @Test
    fun `tai trang dau hien ten so du va danh sach`() = runTest {
        coEvery { getTx("a1", null) } returns AppResult.Success(AccountTransactionPage(listOf(tx("1"), tx("2")), "c2"))
        val s = vm().uiState.value
        assertEquals("Tiền mặt", s.accountName)
        assertEquals(500L, s.currentBalance)
        assertEquals(listOf("1", "2"), s.items.map { it.id })
        assertEquals("c2", s.nextCursor)
        assertTrue(s.canLoadMore)
        assertFalse(s.isLoading)
    }

    @Test
    fun `tai them noi tiep dung cursor va het cursor thi dung`() = runTest {
        coEvery { getTx("a1", null) } returns AppResult.Success(AccountTransactionPage(listOf(tx("1")), "c1"))
        coEvery { getTx("a1", "c1") } returns AppResult.Success(AccountTransactionPage(listOf(tx("2")), null))
        val v = vm()
        v.onEvent(AccountTransactionsUiEvent.OnLoadMore)
        assertEquals(listOf("1", "2"), v.uiState.value.items.map { it.id })
        assertNull(v.uiState.value.nextCursor)
        assertFalse(v.uiState.value.canLoadMore)
        v.onEvent(AccountTransactionsUiEvent.OnLoadMore) // không còn trang, không gọi thêm
        coVerify(exactly = 1) { getTx("a1", "c1") }
    }

    @Test
    fun `tai that bai hien thong bao loi va tai lai thanh cong`() = runTest {
        coEvery { getTx("a1", null) } returns AppResult.Failure(AppError.Network("mat mang"))
        val v = vm()
        assertEquals("mat mang", v.uiState.value.errorMessage)
        assertTrue(v.uiState.value.items.isEmpty())

        coEvery { getTx("a1", null) } returns AppResult.Success(AccountTransactionPage(listOf(tx("9")), null))
        v.onEvent(AccountTransactionsUiEvent.OnRefresh)
        assertNull(v.uiState.value.errorMessage)
        assertEquals(1, v.uiState.value.items.size)
    }

    @Test
    fun `tai them that bai giu nguyen danh sach da co`() = runTest {
        coEvery { getTx("a1", null) } returns AppResult.Success(AccountTransactionPage(listOf(tx("1")), "c1"))
        coEvery { getTx("a1", "c1") } returns AppResult.Failure(AppError.Network("loi"))
        val v = vm()
        v.onEvent(AccountTransactionsUiEvent.OnLoadMore)
        assertEquals(1, v.uiState.value.items.size)
        assertNotNull(v.uiState.value.errorMessage)
        assertFalse(v.uiState.value.isLoadingMore)
    }

    @Test
    fun `lam moi dat lai danh sach ve trang dau`() = runTest {
        coEvery { getTx("a1", null) } returns AppResult.Success(AccountTransactionPage(listOf(tx("1")), "c1"))
        coEvery { getTx("a1", "c1") } returns AppResult.Success(AccountTransactionPage(listOf(tx("2")), null))
        val v = vm()
        v.onEvent(AccountTransactionsUiEvent.OnLoadMore)
        assertEquals(2, v.uiState.value.items.size)
        v.onEvent(AccountTransactionsUiEvent.OnRefresh)
        assertEquals(listOf("1"), v.uiState.value.items.map { it.id })
    }
}

package com.pos.tax.reconciliation.domain.usecase.account

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountDeleteResult
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.model.account.CreateAccountParams
import com.pos.tax.reconciliation.domain.model.account.UpdateAccountParams
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountUseCasesTest {

    private val repository: AccountRepository = mockk()

    private lateinit var getAccountsUseCase: GetAccountsUseCase
    private lateinit var getAccountSummaryUseCase: GetAccountSummaryUseCase
    private lateinit var createAccountUseCase: CreateAccountUseCase
    private lateinit var updateAccountUseCase: UpdateAccountUseCase
    private lateinit var adjustAccountBalanceUseCase: AdjustAccountBalanceUseCase
    private lateinit var closeAccountUseCase: CloseAccountUseCase

    private val dummyAccount = Account(
        id = 1L,
        storeId = 100L,
        name = "Két quầy chính",
        accountType = AccountType.CASH,
        accountNumber = null,
        bankName = null,
        branch = null,
        accountHolderName = null,
        initialBalance = 1_000_000L,
        currentBalance = 3_000_000L,
        currency = "VND",
        isDefault = true,
        status = AccountStatus.ACTIVE,
        description = null,
        createdAt = "2026-10-01T00:00:00Z",
        updatedAt = null
    )

    private val dummySummary = AccountSummary(
        totalBalance = 3_000_000L,
        cashBalance = 3_000_000L,
        bankBalance = 0L,
        eWalletBalance = 0L,
        totalAccounts = 1,
        accounts = listOf(dummyAccount)
    )

    @Before
    fun setUp() {
        getAccountsUseCase = GetAccountsUseCase(repository)
        getAccountSummaryUseCase = GetAccountSummaryUseCase(repository)
        createAccountUseCase = CreateAccountUseCase(repository)
        updateAccountUseCase = UpdateAccountUseCase(repository)
        adjustAccountBalanceUseCase = AdjustAccountBalanceUseCase(repository)
        closeAccountUseCase = CloseAccountUseCase(repository)
    }

    @Test
    fun `GetAccountsUseCase should delegate to repository with filters`() = runTest {
        coEvery { repository.getAccounts(AccountType.CASH, AccountStatus.ACTIVE) } returns AppResult.Success(listOf(dummyAccount))

        val result = getAccountsUseCase(AccountType.CASH, AccountStatus.ACTIVE)

        assertTrue(result is AppResult.Success)
        assertEquals(1, (result as AppResult.Success).data.size)
        coVerify(exactly = 1) { repository.getAccounts(AccountType.CASH, AccountStatus.ACTIVE) }
    }

    @Test
    fun `GetAccountSummaryUseCase should delegate to repository`() = runTest {
        coEvery { repository.getAccountSummary() } returns AppResult.Success(dummySummary)

        val result = getAccountSummaryUseCase()

        assertTrue(result is AppResult.Success)
        assertEquals(3_000_000L, (result as AppResult.Success).data.totalBalance)
        coVerify(exactly = 1) { repository.getAccountSummary() }
    }

    @Test
    fun `CreateAccountUseCase should delegate to repository with params`() = runTest {
        val params = CreateAccountParams(name = "Két mới", initialBalance = 500_000L)
        coEvery { repository.createAccount(params) } returns AppResult.Success(dummyAccount)

        val result = createAccountUseCase(params)

        assertTrue(result is AppResult.Success)
        assertEquals(dummyAccount, (result as AppResult.Success).data)
        coVerify(exactly = 1) { repository.createAccount(params) }
    }

    @Test
    fun `UpdateAccountUseCase should delegate to repository with id and params`() = runTest {
        val params = UpdateAccountParams(name = "Két sửa tên")
        coEvery { repository.updateAccount(1L, params) } returns AppResult.Success(dummyAccount.copy(name = "Két sửa tên"))

        val result = updateAccountUseCase(1L, params)

        assertTrue(result is AppResult.Success)
        assertEquals("Két sửa tên", (result as AppResult.Success).data.name)
        coVerify(exactly = 1) { repository.updateAccount(1L, params) }
    }

    @Test
    fun `AdjustAccountBalanceUseCase should delegate to repository with id and params`() = runTest {
        val params = AdjustAccountBalanceParams(adjustedBalance = 2_500_000L, reason = "Cân đối cuối ngày")
        coEvery { repository.adjustAccountBalance(1L, params) } returns AppResult.Success(dummyAccount.copy(currentBalance = 2_500_000L))

        val result = adjustAccountBalanceUseCase(1L, params)

        assertTrue(result is AppResult.Success)
        assertEquals(2_500_000L, (result as AppResult.Success).data.currentBalance)
        coVerify(exactly = 1) { repository.adjustAccountBalance(1L, params) }
    }

    @Test
    fun `CloseAccountUseCase should delegate to repository with accountId`() = runTest {
        val deleteResult = AccountDeleteResult("Đã đóng", 1L, "CLOSED")
        coEvery { repository.closeAccount(1L) } returns AppResult.Success(deleteResult)

        val result = closeAccountUseCase(1L)

        assertTrue(result is AppResult.Success)
        assertEquals("CLOSED", (result as AppResult.Success).data.status)
        coVerify(exactly = 1) { repository.closeAccount(1L) }
    }
}

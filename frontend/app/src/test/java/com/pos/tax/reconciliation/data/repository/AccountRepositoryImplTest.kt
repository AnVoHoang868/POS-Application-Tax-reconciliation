package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.remote.api.AccountApiService
import com.pos.tax.reconciliation.data.remote.dto.account.AccountAdjustBalanceRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountCreateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountDeleteResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountSummaryResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountUpdateRequestDto
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.model.account.CreateAccountParams
import com.pos.tax.reconciliation.domain.model.account.UpdateAccountParams
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class AccountRepositoryImplTest {

    private val apiService: AccountApiService = mockk()
    private lateinit var repository: AccountRepositoryImpl

    private val dummyAccountDto = AccountResponseDto(
        id = 1L,
        storeId = 100L,
        name = "Két quầy 1",
        accountType = "CASH",
        initialBalance = 1_000_000L,
        currentBalance = 2_500_000L,
        currency = "VND",
        isDefault = true,
        status = "ACTIVE",
        createdAt = "2026-10-01T08:00:00Z"
    )

    private val dummySummaryDto = AccountSummaryResponseDto(
        totalBalance = 5_000_000L,
        cashBalance = 2_500_000L,
        bankBalance = 2_500_000L,
        eWalletBalance = 0L,
        totalAccounts = 2,
        accounts = listOf(dummyAccountDto)
    )

    @Before
    fun setUp() {
        repository = AccountRepositoryImpl(apiService)
    }

    @Test
    fun `getAccounts should return list of accounts on HTTP 200`() = runTest {
        coEvery {
            apiService.listAccounts(accountType = "CASH", status = "ACTIVE")
        } returns Response.success(listOf(dummyAccountDto))

        val result = repository.getAccounts(
            accountType = AccountType.CASH,
            status = AccountStatus.ACTIVE
        )

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(1, data.size)
        assertEquals(1L, data[0].id)
        assertEquals(AccountType.CASH, data[0].accountType)

        coVerify(exactly = 1) {
            apiService.listAccounts(accountType = "CASH", status = "ACTIVE")
        }
    }

    @Test
    fun `getAccounts should return HttpError 403 when Staff is forbidden`() = runTest {
        coEvery {
            apiService.listAccounts(any(), any())
        } returns Response.error(403, "Quyền STAFF bị từ chối truy cập sổ quỹ".toResponseBody())

        val result = repository.getAccounts()

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.HttpError)
        assertEquals(403, (error as AppError.HttpError).code)
    }

    @Test
    fun `getAccounts should return NetworkError on IOException`() = runTest {
        coEvery {
            apiService.listAccounts(any(), any())
        } throws IOException("Connection reset by peer")

        val result = repository.getAccounts()

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.NetworkError)
    }

    @Test
    fun `getAccountSummary should return summary on HTTP 200`() = runTest {
        coEvery {
            apiService.getAccountsSummary()
        } returns Response.success(dummySummaryDto)

        val result = repository.getAccountSummary()

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(5_000_000L, data.totalBalance)
        assertEquals(2_500_000L, data.cashBalance)
        assertEquals(2, data.totalAccounts)
    }

    @Test
    fun `getAccountById should return account on HTTP 200`() = runTest {
        coEvery {
            apiService.getAccount(1L)
        } returns Response.success(dummyAccountDto)

        val result = repository.getAccountById(1L)

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(1L, data.id)
        assertEquals("Két quầy 1", data.name)
    }

    @Test
    fun `getAccountById should return HttpError 404 when not found`() = runTest {
        coEvery {
            apiService.getAccount(999L)
        } returns Response.error(404, "Tài khoản không tồn tại".toResponseBody())

        val result = repository.getAccountById(999L)

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.HttpError)
        assertEquals(404, (error as AppError.HttpError).code)
    }

    @Test
    fun `createAccount should call api with correct dto and return created Account`() = runTest {
        val params = CreateAccountParams(
            name = "MBBank Store",
            accountType = AccountType.BANK,
            accountNumber = "0987654321",
            bankName = "MBBank",
            initialBalance = 10_000_000L,
            isDefault = true
        )
        val expectedDto = dummyAccountDto.copy(
            id = 2L,
            name = "MBBank Store",
            accountType = "BANK",
            accountNumber = "0987654321",
            bankName = "MBBank",
            initialBalance = 10_000_000L
        )
        coEvery {
            apiService.createAccount(any())
        } returns Response.success(expectedDto)

        val result = repository.createAccount(params)

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(2L, data.id)
        assertEquals("MBBank Store", data.name)
        assertEquals(AccountType.BANK, data.accountType)

        coVerify(exactly = 1) {
            apiService.createAccount(
                match {
                    it.name == "MBBank Store" &&
                            it.accountType == "BANK" &&
                            it.accountNumber == "0987654321" &&
                            it.initialBalance == 10_000_000L
                }
            )
        }
    }

    @Test
    fun `updateAccount should call patchAccount with correct payload`() = runTest {
        val params = UpdateAccountParams(
            name = "Két quầy 1 Đổi tên",
            status = AccountStatus.INACTIVE
        )
        val updatedDto = dummyAccountDto.copy(
            name = "Két quầy 1 Đổi tên",
            status = "INACTIVE"
        )
        coEvery {
            apiService.patchAccount(1L, any())
        } returns Response.success(updatedDto)

        val result = repository.updateAccount(1L, params)

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals("Két quầy 1 Đổi tên", data.name)
        assertEquals(AccountStatus.INACTIVE, data.status)

        coVerify(exactly = 1) {
            apiService.patchAccount(
                1L,
                match { it.name == "Két quầy 1 Đổi tên" && it.status == "INACTIVE" }
            )
        }
    }

    @Test
    fun `adjustAccountBalance should post adjustment and return updated account`() = runTest {
        val params = AdjustAccountBalanceParams(
            adjustedBalance = 3_000_000L,
            reason = "Cân đối kiểm quỹ cuối ca"
        )
        val adjustedDto = dummyAccountDto.copy(currentBalance = 3_000_000L)
        coEvery {
            apiService.adjustAccountBalance(1L, any())
        } returns Response.success(adjustedDto)

        val result = repository.adjustAccountBalance(1L, params)

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(3_000_000L, data.currentBalance)

        coVerify(exactly = 1) {
            apiService.adjustAccountBalance(
                1L,
                match { it.adjustedBalance == 3_000_000L && it.reason == "Cân đối kiểm quỹ cuối ca" }
            )
        }
    }

    @Test
    fun `closeAccount should call delete endpoint and return AccountDeleteResult`() = runTest {
        val deleteDto = AccountDeleteResponseDto(
            message = "Đã đóng tài khoản 'Két quầy 1' thành công.",
            accountId = 1L,
            status = "CLOSED"
        )
        coEvery {
            apiService.closeAccount(1L)
        } returns Response.success(deleteDto)

        val result = repository.closeAccount(1L)

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(1L, data.accountId)
        assertEquals("CLOSED", data.status)
        assertEquals("Đã đóng tài khoản 'Két quầy 1' thành công.", data.message)

        coVerify(exactly = 1) {
            apiService.closeAccount(1L)
        }
    }
}

package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.api.AccountApiService
import com.pos.tax.reconciliation.data.remote.dto.account.AccountAdjustBalanceRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountTransactionDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountTransferRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountTransferResponseDto
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.model.account.TransferParams
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class AccountRepositoryImplTest {

    private val api = mockk<AccountApiService>()
    private val repo = AccountRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private fun txn(id: String, amount: Long) = AccountTransactionDto(
        id = id, accountId = "a", txnType = "ADJUSTMENT", signedAmount = amount, balanceAfter = 10, occurredAt = "t"
    )

    @Test
    fun closeUsesPostAndReturnsClosedAccount() = runTest {
        coEvery { api.closeAccount("a1") } returns ok(
            AccountResponseDto(id = "a1", storeId = "s", name = "n", accountType = "CASH", status = "CLOSED", createdAt = "t")
        )
        val res = repo.closeAccount("a1")
        assertTrue(res is AppResult.Success)
        assertEquals("CLOSED", (res as AppResult.Success).data.status.value)
        coVerify(exactly = 1) { api.closeAccount("a1") }
    }

    @Test
    fun adjustSendsClientIdActualBalanceAndReason() = runTest {
        val body = slot<AccountAdjustBalanceRequestDto>()
        coEvery { api.adjustAccountBalance("a1", capture(body)) } returns ok(txn("req-1", 5))
        repo.adjustAccountBalance("a1", AdjustAccountBalanceParams("req-1", 1_000_000, "kiểm kê cuối ngày"))
        assertEquals("req-1", body.captured.id)
        assertEquals(1_000_000L, body.captured.actualBalance)
        assertEquals("kiểm kê cuối ngày", body.captured.reason)
    }

    @Test
    fun transferMapsRequestAndReturnsBothLedgerRows() = runTest {
        val body = slot<AccountTransferRequestDto>()
        coEvery { api.transfer(capture(body)) } returns ok(
            AccountTransferResponseDto("req-2", listOf(txn("o", -100), txn("i", 100)))
        )
        val res = repo.transfer(TransferParams("req-2", "from", "to", 100, "ghi chú"))
        assertEquals("from", body.captured.fromAccountId)
        assertEquals("to", body.captured.toAccountId)
        assertEquals(100L, body.captured.amount)
        assertEquals(2, (res as AppResult.Success).data.size)
    }

    @Test
    fun transactionsPassCursorAndExposeNextCursor() = runTest {
        coEvery { api.listTransactions("a1", null, 50, "c1") } returns ok(Page(listOf(txn("x", 1)), "c2", 9))
        val res = repo.getTransactions("a1", "c1") as AppResult.Success
        assertEquals("c2", res.data.nextCursor)
        assertEquals(1, res.data.items.size)
    }
}

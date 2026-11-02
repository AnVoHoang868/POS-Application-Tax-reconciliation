package com.pos.tax.reconciliation.data.remote.dto.account

import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDtoMappingTest {

    private val id = "0190aaaa-0000-7000-8000-000000000001"

    @Test
    fun accountDtoMapsUuidIdsAndRenamedFields() {
        val acc = AccountResponseDto(
            id = id, storeId = "store-1", name = "MB chính", accountType = "BANK", bankCode = "MB",
            bankName = "MB Bank", accountNumber = "0123456789", accountHolder = "NGUYEN VAN A",
            openingBalance = 500_000, currentBalance = 750_000, allowNegative = true, isDefault = true,
            status = "INACTIVE", createdAt = "2026-10-01T00:00:00Z", closedAt = null
        ).toDomain()
        assertEquals(id, acc.id)
        assertEquals(AccountType.BANK, acc.accountType)
        assertEquals("MB", acc.bankCode)
        assertEquals("NGUYEN VAN A", acc.accountHolderName)
        assertEquals(500_000L, acc.initialBalance)
        assertEquals(750_000L, acc.currentBalance)
        assertTrue(acc.allowNegative)
        assertEquals(AccountStatus.INACTIVE, acc.status)
        assertNull(acc.closedAt)
    }

    @Test
    fun unknownTypeFallsBackToCashAndStatusToActive() {
        val acc = AccountResponseDto(
            id = id, storeId = "s", name = "x", accountType = "???", status = "???", createdAt = "t"
        ).toDomain()
        assertEquals(AccountType.CASH, acc.accountType)
        assertEquals(AccountStatus.ACTIVE, acc.status)
        assertFalse(acc.allowNegative)
    }

    @Test
    fun transactionDtoMapsSignedAmountAndBalanceAfter() {
        val txn = AccountTransactionDto(
            id = id, accountId = "a", txnType = "TRANSFER_OUT", signedAmount = -200_000,
            balanceAfter = 300_000, note = "chuyển quỹ", occurredAt = "2026-10-02T03:00:00Z"
        ).toDomain()
        assertEquals(-200_000L, txn.signedAmount)
        assertEquals(300_000L, txn.balanceAfter)
        assertEquals("TRANSFER_OUT", txn.txnType)
    }

    @Test
    fun transferResponseWithoutBalanceAfterMapsToNullForNonViewers() {
        val dto = AccountTransferResponseDto(
            id = "t1",
            transactions = listOf(
                AccountTransactionDto(id = "o", accountId = "a", txnType = "TRANSFER_OUT", signedAmount = -1, balanceAfter = null, occurredAt = "t"),
                AccountTransactionDto(id = "i", accountId = "b", txnType = "TRANSFER_IN", signedAmount = 1, balanceAfter = null, occurredAt = "t")
            )
        )
        val rows = dto.transactions.map { it.toDomain() }
        assertEquals(listOf<Long?>(null, null), rows.map { it.balanceAfter })
    }

    @Test
    fun transactionDtoKeepsRefTypeSoReversalRowsCanBeRecognized() {
        val txn = AccountTransactionDto(
            id = id, accountId = "a", txnType = "EXPENSE_OUT", signedAmount = 100, balanceAfter = 5,
            refType = "EXPENSE_VOID", occurredAt = "2026-10-02T03:00:00Z"
        ).toDomain()
        assertEquals("EXPENSE_VOID", txn.refType)
    }

    @Test
    fun summaryMapsAccounts() {
        val dto = AccountSummaryResponseDto(
            totalBalance = 3, cashBalance = 1, bankBalance = 2, eWalletBalance = 0, totalAccounts = 1,
            accounts = listOf(AccountResponseDto(id = id, storeId = "s", name = "n", accountType = "CASH", createdAt = "t"))
        )
        assertEquals(id, dto.toDomain().accounts.single().id)
    }
}

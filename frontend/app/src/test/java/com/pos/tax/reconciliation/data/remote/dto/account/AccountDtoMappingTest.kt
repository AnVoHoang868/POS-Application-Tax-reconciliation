package com.pos.tax.reconciliation.data.remote.dto.account

import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDtoMappingTest {

    @Test
    fun `AccountResponseDto toDomain should map all fields correctly`() {
        val dto = AccountResponseDto(
            id = 1L,
            storeId = 100L,
            name = "Két quầy 1",
            accountType = "CASH",
            accountNumber = null,
            bankName = null,
            branch = null,
            accountHolderName = null,
            initialBalance = 1_000_000L,
            currentBalance = 3_500_000L,
            currency = "VND",
            isDefault = true,
            status = "ACTIVE",
            description = "Két tiền mặt mở quầy",
            createdAt = "2026-10-01T08:00:00Z",
            updatedAt = "2026-10-01T12:00:00Z"
        )

        val domain = dto.toDomain()

        assertEquals(1L, domain.id)
        assertEquals(100L, domain.storeId)
        assertEquals("Két quầy 1", domain.name)
        assertEquals(AccountType.CASH, domain.accountType)
        assertEquals(1_000_000L, domain.initialBalance)
        assertEquals(3_500_000L, domain.currentBalance)
        assertEquals("VND", domain.currency)
        assertTrue(domain.isDefault)
        assertEquals(AccountStatus.ACTIVE, domain.status)
        assertEquals("Két tiền mặt mở quầy", domain.description)
        assertEquals("2026-10-01T08:00:00Z", domain.createdAt)
        assertEquals("2026-10-01T12:00:00Z", domain.updatedAt)
    }

    @Test
    fun `AccountResponseDto toDomain with Bank details and custom status`() {
        val dto = AccountResponseDto(
            id = 2L,
            storeId = 100L,
            name = "MBBank Thu Ngân",
            accountType = "BANK",
            accountNumber = "999888777",
            bankName = "MB",
            branch = "Hà Đông",
            accountHolderName = "CONG TY TNHH ABC",
            initialBalance = 0L,
            currentBalance = 15_000_000L,
            currency = "VND",
            isDefault = false,
            status = "CLOSED",
            description = null,
            createdAt = "2026-10-01T08:00:00Z",
            updatedAt = null
        )

        val domain = dto.toDomain()

        assertEquals(2L, domain.id)
        assertEquals(AccountType.BANK, domain.accountType)
        assertEquals("999888777", domain.accountNumber)
        assertEquals("MB", domain.bankName)
        assertEquals("Hà Đông", domain.branch)
        assertEquals("CONG TY TNHH ABC", domain.accountHolderName)
        assertEquals(AccountStatus.CLOSED, domain.status)
        assertFalse(domain.isDefault)
    }

    @Test
    fun `AccountSummaryResponseDto toDomain should map summary and list of accounts`() {
        val accountDto1 = AccountResponseDto(
            id = 1L,
            storeId = 100L,
            name = "Két quầy",
            accountType = "CASH",
            initialBalance = 500_000L,
            currentBalance = 2_000_000L,
            createdAt = "2026-10-01T08:00:00Z"
        )
        val accountDto2 = AccountResponseDto(
            id = 2L,
            storeId = 100L,
            name = "Techcombank",
            accountType = "BANK",
            initialBalance = 0L,
            currentBalance = 8_000_000L,
            createdAt = "2026-10-01T08:00:00Z"
        )

        val summaryDto = AccountSummaryResponseDto(
            totalBalance = 10_000_000L,
            cashBalance = 2_000_000L,
            bankBalance = 8_000_000L,
            eWalletBalance = 0L,
            totalAccounts = 2,
            accounts = listOf(accountDto1, accountDto2)
        )

        val summary = summaryDto.toDomain()

        assertEquals(10_000_000L, summary.totalBalance)
        assertEquals(2_000_000L, summary.cashBalance)
        assertEquals(8_000_000L, summary.bankBalance)
        assertEquals(0L, summary.eWalletBalance)
        assertEquals(2, summary.totalAccounts)
        assertEquals(2, summary.accounts.size)
        assertEquals(AccountType.CASH, summary.accounts[0].accountType)
        assertEquals(AccountType.BANK, summary.accounts[1].accountType)
    }

    @Test
    fun `AccountDeleteResponseDto toDomain should map result correctly`() {
        val dto = AccountDeleteResponseDto(
            message = "Tài khoản đã bị đóng",
            accountId = 5L,
            status = "CLOSED"
        )

        val result = dto.toDomain()

        assertEquals("Tài khoản đã bị đóng", result.message)
        assertEquals(5L, result.accountId)
        assertEquals("CLOSED", result.status)
    }
}

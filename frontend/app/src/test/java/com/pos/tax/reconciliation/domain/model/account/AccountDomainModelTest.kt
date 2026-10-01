package com.pos.tax.reconciliation.domain.model.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDomainModelTest {

    @Test
    fun `AccountType fromString should parse valid types case-insensitively and fallback to CASH`() {
        assertEquals(AccountType.CASH, AccountType.fromString("CASH"))
        assertEquals(AccountType.CASH, AccountType.fromString("cash"))
        assertEquals(AccountType.BANK, AccountType.fromString("BANK"))
        assertEquals(AccountType.BANK, AccountType.fromString("bank"))
        assertEquals(AccountType.E_WALLET, AccountType.fromString("E_WALLET"))
        assertEquals(AccountType.E_WALLET, AccountType.fromString("e_wallet"))
        assertEquals(AccountType.CASH, AccountType.fromString("UNKNOWN"))
        assertEquals(AccountType.CASH, AccountType.fromString(null))
    }

    @Test
    fun `AccountStatus fromString should parse valid statuses case-insensitively and fallback to ACTIVE`() {
        assertEquals(AccountStatus.ACTIVE, AccountStatus.fromString("ACTIVE"))
        assertEquals(AccountStatus.ACTIVE, AccountStatus.fromString("active"))
        assertEquals(AccountStatus.INACTIVE, AccountStatus.fromString("INACTIVE"))
        assertEquals(AccountStatus.INACTIVE, AccountStatus.fromString("inactive"))
        assertEquals(AccountStatus.CLOSED, AccountStatus.fromString("CLOSED"))
        assertEquals(AccountStatus.CLOSED, AccountStatus.fromString("closed"))
        assertEquals(AccountStatus.ACTIVE, AccountStatus.fromString("UNKNOWN"))
        assertEquals(AccountStatus.ACTIVE, AccountStatus.fromString(null))
    }

    @Test
    fun `CreateAccountParams should have valid default values`() {
        val params = CreateAccountParams(name = "Két quầy 1")

        assertEquals("Két quầy 1", params.name)
        assertEquals(AccountType.CASH, params.accountType)
        assertNull(params.accountNumber)
        assertNull(params.bankName)
        assertNull(params.branch)
        assertNull(params.accountHolderName)
        assertEquals(0L, params.initialBalance)
        assertEquals("VND", params.currency)
        assertFalse(params.isDefault)
        assertNull(params.description)
    }

    @Test
    fun `UpdateAccountParams should hold updated fields`() {
        val params = UpdateAccountParams(
            name = "MB Bank Updated",
            accountNumber = "123456789",
            bankName = "MBBank",
            branch = "Hà Nội",
            accountHolderName = "NGUYEN VAN A",
            isDefault = true,
            status = AccountStatus.ACTIVE,
            description = "Tài khoản nhận tiền chính"
        )

        assertEquals("MB Bank Updated", params.name)
        assertEquals("123456789", params.accountNumber)
        assertEquals("MBBank", params.bankName)
        assertEquals("Hà Nội", params.branch)
        assertEquals("NGUYEN VAN A", params.accountHolderName)
        assertTrue(params.isDefault == true)
        assertEquals(AccountStatus.ACTIVE, params.status)
        assertEquals("Tài khoản nhận tiền chính", params.description)
    }

    @Test
    fun `AdjustAccountBalanceParams should contain balance and reason`() {
        val params = AdjustAccountBalanceParams(
            adjustedBalance = 5_000_000L,
            reason = "Kiểm kê két tiền cuối ca sáng"
        )

        assertEquals(5_000_000L, params.adjustedBalance)
        assertEquals("Kiểm kê két tiền cuối ca sáng", params.reason)
    }

    @Test
    fun `AccountDeleteResult should hold message, accountId and status`() {
        val result = AccountDeleteResult(
            message = "Đã đóng tài khoản thành công",
            accountId = 12L,
            status = "CLOSED"
        )

        assertEquals("Đã đóng tài khoản thành công", result.message)
        assertEquals(12L, result.accountId)
        assertEquals("CLOSED", result.status)
    }
}

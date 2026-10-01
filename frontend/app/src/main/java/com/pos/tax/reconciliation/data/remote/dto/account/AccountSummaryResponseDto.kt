package com.pos.tax.reconciliation.data.remote.dto.account

import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountSummaryResponseDto(
    @Json(name = "total_balance") val totalBalance: Long,
    @Json(name = "cash_balance") val cashBalance: Long,
    @Json(name = "bank_balance") val bankBalance: Long,
    @Json(name = "e_wallet_balance") val eWalletBalance: Long,
    @Json(name = "total_accounts") val totalAccounts: Int,
    @Json(name = "accounts") val accounts: List<AccountResponseDto> = emptyList()
) {
    fun toDomain(): AccountSummary = AccountSummary(
        totalBalance = totalBalance,
        cashBalance = cashBalance,
        bankBalance = bankBalance,
        eWalletBalance = eWalletBalance,
        totalAccounts = totalAccounts,
        accounts = accounts.map { it.toDomain() }
    )
}

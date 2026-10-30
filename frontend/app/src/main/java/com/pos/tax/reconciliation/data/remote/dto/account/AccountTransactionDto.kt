package com.pos.tax.reconciliation.data.remote.dto.account

import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountTransactionDto(
    @Json(name = "id") val id: String,
    @Json(name = "account_id") val accountId: String,
    @Json(name = "txn_type") val txnType: String,
    @Json(name = "signed_amount") val signedAmount: Long,
    @Json(name = "balance_after") val balanceAfter: Long? = null,
    @Json(name = "ref_type") val refType: String? = null,
    @Json(name = "ref_id") val refId: String? = null,
    @Json(name = "note") val note: String? = null,
    @Json(name = "occurred_at") val occurredAt: String
) {
    fun toDomain() = AccountTransaction(
        id = id,
        accountId = accountId,
        txnType = txnType,
        signedAmount = signedAmount,
        balanceAfter = balanceAfter,
        refType = refType,
        note = note,
        occurredAt = occurredAt
    )
}

@JsonClass(generateAdapter = true)
data class AccountTransferResponseDto(
    @Json(name = "id") val id: String,
    @Json(name = "transactions") val transactions: List<AccountTransactionDto> = emptyList()
)

package com.pos.tax.reconciliation.domain.model.account

/** Một dòng sổ cái của tài khoản; [signedAmount] âm là chi, dương là thu. */
data class AccountTransaction(
    val id: String,
    val accountId: String,
    val txnType: String,
    val signedAmount: Long,
    val balanceAfter: Long,
    val note: String?,
    val occurredAt: String
)

data class AccountTransactionPage(
    val items: List<AccountTransaction>,
    val nextCursor: String?
)

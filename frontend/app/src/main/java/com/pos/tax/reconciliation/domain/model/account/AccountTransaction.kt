package com.pos.tax.reconciliation.domain.model.account

/** Một dòng sổ cái của tài khoản; [signedAmount] âm là chi, dương là thu. */
data class AccountTransaction(
    val id: String,
    val accountId: String,
    val txnType: String,
    val signedAmount: Long,
    /** Số dư sau giao dịch; null khi người xem không được thấy số dư (ví dụ phản hồi chuyển quỹ của người không can_view_balances). */
    val balanceAfter: Long? = null,
    val note: String?,
    val occurredAt: String,
    val refType: String? = null
)

data class AccountTransactionPage(
    val items: List<AccountTransaction>,
    val nextCursor: String?
)

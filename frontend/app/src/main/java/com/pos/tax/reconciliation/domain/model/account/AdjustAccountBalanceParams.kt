package com.pos.tax.reconciliation.domain.model.account

/** [requestId] sinh một lần khi mở hộp thoại; thử lại sau lỗi mạng dùng lại cùng id. */
data class AdjustAccountBalanceParams(
    val requestId: String,
    val actualBalance: Long,
    val reason: String
)

data class TransferParams(
    val requestId: String,
    val fromAccountId: String,
    val toAccountId: String,
    val amount: Long,
    val note: String? = null
)

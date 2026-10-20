package com.pos.tax.reconciliation.ui.feature.account.transactions

import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.domain.model.account.AccountType

data class AccountTransactionsUiState(
    val accountName: String = "",
    val currentBalance: Long? = null,
    val accountType: AccountType? = null,
    val accountNumber: String? = null,
    val items: List<AccountTransaction> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null
) {
    val canLoadMore: Boolean get() = nextCursor != null && !isLoadingMore && !isLoading
}

sealed interface AccountTransactionsUiEvent {
    data object OnRefresh : AccountTransactionsUiEvent
    data object OnLoadMore : AccountTransactionsUiEvent
}

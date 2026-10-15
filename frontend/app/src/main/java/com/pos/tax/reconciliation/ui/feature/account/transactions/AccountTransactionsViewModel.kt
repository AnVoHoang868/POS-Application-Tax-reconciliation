package com.pos.tax.reconciliation.ui.feature.account.transactions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountByIdUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountTransactionsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountTransactionsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getTransactions: GetAccountTransactionsUseCase,
    private val getAccountById: GetAccountByIdUseCase
) : ViewModel() {

    private val accountId: String = checkNotNull(savedStateHandle[ARG_ACCOUNT_ID])

    private val _uiState = MutableStateFlow(AccountTransactionsUiState())
    val uiState: StateFlow<AccountTransactionsUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun onEvent(event: AccountTransactionsUiEvent) {
        when (event) {
            AccountTransactionsUiEvent.OnRefresh -> refresh()
            AccountTransactionsUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            getAccountById(accountId).onSuccess { acc ->
                _uiState.update { it.copy(
                        accountName = acc.name,
                        currentBalance = acc.currentBalance,
                        accountType = acc.accountType,
                        accountNumber = acc.accountNumber
                    ) }
            }
            getTransactions(accountId)
                .onSuccess { page ->
                    _uiState.update { it.copy(items = page.items, nextCursor = page.nextCursor, isLoading = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
                }
        }
    }

    private fun loadMore() {
        val cursor = _uiState.value.nextCursor ?: return
        if (!_uiState.value.canLoadMore) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            getTransactions(accountId, cursor)
                .onSuccess { page ->
                    _uiState.update {
                        it.copy(items = it.items + page.items, nextCursor = page.nextCursor, isLoadingMore = false)
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoadingMore = false, errorMessage = err.message) }
                }
        }
    }

    companion object {
        const val ARG_ACCOUNT_ID = "accountId"
    }
}

package com.pos.tax.reconciliation.ui.feature.returns.lookup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.domain.usecase.returns.LookupReturnableInvoicesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tra hóa đơn đủ điều kiện trả: theo mã hóa đơn, số điện thoại khách hoặc serial. */
@HiltViewModel
class ReturnLookupViewModel @Inject constructor(
    private val lookup: LookupReturnableInvoicesUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReturnLookupUiState())
    val uiState: StateFlow<ReturnLookupUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun onEvent(event: ReturnLookupUiEvent) {
        when (event) {
            is ReturnLookupUiEvent.OnQueryChanged -> {
                val value = event.value.take(MAX_QUERY_LENGTH)
                _uiState.update { it.copy(query = value) }
                scheduleSearch()
            }
            ReturnLookupUiEvent.OnRetry -> search(delayMs = 0L)
        }
    }

    private fun scheduleSearch() = search(delayMs = SEARCH_DEBOUNCE_MS)

    private fun search(delayMs: Long) {
        searchJob?.cancel()
        val query = _uiState.value.query.trim()
        if (query.isEmpty()) {
            _uiState.update { it.copy(invoices = emptyList(), hasSearched = false, isLoading = false, loadError = null) }
            return
        }
        searchJob = viewModelScope.launch {
            if (delayMs > 0) delay(delayMs)
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = lookup(query)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, invoices = result.data, hasSearched = true)
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, loadError = result.error.displayMessage, hasSearched = true)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
        const val MAX_QUERY_LENGTH = 100
    }
}

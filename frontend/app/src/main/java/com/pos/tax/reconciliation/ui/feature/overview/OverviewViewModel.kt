package com.pos.tax.reconciliation.ui.feature.overview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OverviewViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(OverviewUiState())
    val uiState: StateFlow<OverviewUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<OverviewUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: OverviewUiEvent) {
        when (event) {
            is OverviewUiEvent.OnTimeFilterSelected -> {
                _uiState.update { it.copy(timeFilter = event.filter) }
            }
            OverviewUiEvent.OnQuickActionSell -> {
                viewModelScope.launch { _uiEffect.send(OverviewUiEffect.NavigateToPos) }
            }
            OverviewUiEvent.OnQuickActionImport -> {
                viewModelScope.launch { _uiEffect.send(OverviewUiEffect.NavigateToImports) }
            }
            OverviewUiEvent.OnQuickActionExpense -> {
                viewModelScope.launch { _uiEffect.send(OverviewUiEffect.ShowToast("Tính năng Lập phiếu chi sắp ra mắt")) }
            }
        }
    }
}

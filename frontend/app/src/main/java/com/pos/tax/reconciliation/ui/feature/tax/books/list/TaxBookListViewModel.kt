package com.pos.tax.reconciliation.ui.feature.tax.books.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.vnToday
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class TaxBookListViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    clock: AppClock
) : ViewModel() {

    private val _uiState = MutableStateFlow(TaxBookListUiState(year = clock.vnToday().year, access = permissionChecker.currentTaxAccess()))
    val uiState: StateFlow<TaxBookListUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxBookListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        viewModelScope.launch { permissionChecker.taxAccessFlow().collect { access -> _uiState.update { it.copy(access = access) } } }
    }

    fun onEvent(event: TaxBookListUiEvent) {
        when (event) {
            is TaxBookListUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is TaxBookListUiEvent.OnOpenBook -> {
                val s = _uiState.value
                // Rows are dimmed offline (design Q-9): a book cannot be read without the network.
                if (s.isOnline && s.access.canView && BookCatalog.find(event.code) != null) {
                    viewModelScope.launch { _uiEffect.send(TaxBookListUiEffect.NavigateToBook(event.code)) }
                }
            }
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.suppliers.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSuppliersUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class SupplierListViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getSuppliers: GetSuppliersUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SupplierListUiState(canCreate = permissionChecker.has(Permissions.IMPORT_CREATE))
    )
    val uiState: StateFlow<SupplierListUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canCreate = permissionChecker.has(Permissions.IMPORT_CREATE)) }
    }

    private val _uiEffect = Channel<SupplierListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: SupplierListUiEvent) {
        when (event) {
            // Quay lại từ màn chi tiết/form thì tải lại để thấy thay đổi.
            SupplierListUiEvent.OnScreenResumed -> {
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            SupplierListUiEvent.OnRefresh -> reload(showSpinner = true)
            is SupplierListUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(query = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            is SupplierListUiEvent.OnFilterSelected -> {
                _uiState.update { it.copy(quickFilter = event.filter) }
                reload(showSpinner = true)
            }
            SupplierListUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            val state = _uiState.value
            when (val result = getSuppliers(state.quickFilter.toFilter(state.query), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        suppliers = result.data.items,
                        nextCursor = result.data.nextCursor,
                        total = result.data.total
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadMore() {
        val state = _uiState.value
        val cursor = state.nextCursor ?: return
        if (state.isLoadingMore || state.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            when (val result = getSuppliers(state.quickFilter.toFilter(state.query), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        suppliers = it.suppliers + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(SupplierListUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}

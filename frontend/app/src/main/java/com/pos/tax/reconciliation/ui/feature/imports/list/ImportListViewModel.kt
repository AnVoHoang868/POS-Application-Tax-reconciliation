package com.pos.tax.reconciliation.ui.feature.imports.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.importreceipt.GetImportReceiptsUseCase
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
class ImportListViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getReceipts: GetImportReceiptsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ImportListUiState(canCreate = permissionChecker.has(Permissions.IMPORT_CREATE))
    )
    val uiState: StateFlow<ImportListUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canCreate = permissionChecker.has(Permissions.IMPORT_CREATE)) }
    }

    private val _uiEffect = Channel<ImportListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: ImportListUiEvent) {
        when (event) {
            // Quay lại từ màn lập phiếu/chi tiết thì tải lại để thấy phiếu mới hoặc phiếu vừa hủy.
            ImportListUiEvent.OnScreenResumed -> {
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            ImportListUiEvent.OnRefresh -> reload(showSpinner = true)
            is ImportListUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(query = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            is ImportListUiEvent.OnFilterSelected -> {
                _uiState.update { it.copy(quickFilter = event.filter) }
                reload(showSpinner = true)
            }
            ImportListUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            val state = _uiState.value
            when (val result = getReceipts(state.quickFilter.toFilter(state.query), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        receipts = result.data.items,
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
            when (val result = getReceipts(state.quickFilter.toFilter(state.query), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        receipts = it.receipts + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(ImportListUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}

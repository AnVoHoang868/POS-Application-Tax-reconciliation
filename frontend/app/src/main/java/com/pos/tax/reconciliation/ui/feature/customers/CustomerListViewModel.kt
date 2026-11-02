package com.pos.tax.reconciliation.ui.feature.customers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.customer.CustomerFilter
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomersUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetLoyaltyConfigUseCase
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
class CustomerListViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getCustomers: GetCustomersUseCase,
    private val getLoyaltyConfig: GetLoyaltyConfigUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CustomerListUiState(canCreate = permissionChecker.has(Permissions.SALE_CREATE))
    )
    val uiState: StateFlow<CustomerListUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canCreate = permissionChecker.has(Permissions.SALE_CREATE)) }
    }

    private val _uiEffect = Channel<CustomerListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: CustomerListUiEvent) {
        when (event) {
            // Quay lại từ màn chi tiết/form thì tải lại để thấy thay đổi.
            CustomerListUiEvent.OnScreenResumed -> {
                if (!firstLoadDone) loadLoyalty()
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            CustomerListUiEvent.OnRefresh -> reload(showSpinner = true)
            is CustomerListUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(query = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            is CustomerListUiEvent.OnStatusSelected -> {
                _uiState.update { it.copy(status = event.status) }
                reload(showSpinner = true)
            }
            CustomerListUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun filterOf(state: CustomerListUiState) = CustomerFilter(state.query, state.status)

    /** Lỗi đọc cấu hình thì coi như tắt tích điểm, không chặn danh sách. */
    private fun loadLoyalty() {
        viewModelScope.launch {
            val result = getLoyaltyConfig()
            val enabled = result is AppResult.Success && result.data.isEnabled
            _uiState.update { it.copy(loyaltyEnabled = enabled) }
        }
    }

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            when (val result = getCustomers(filterOf(_uiState.value), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        customers = result.data.items,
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
            when (val result = getCustomers(filterOf(state), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        customers = it.customers + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(CustomerListUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}

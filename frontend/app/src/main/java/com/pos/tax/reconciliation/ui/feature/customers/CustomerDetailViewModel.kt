package com.pos.tax.reconciliation.ui.feature.customers

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.customer.DeleteCustomerUseCase
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomerInvoicesUseCase
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomerUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetLoyaltyConfigUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val ARG_CUSTOMER_ID = "customerId"

@HiltViewModel
class CustomerDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getCustomer: GetCustomerUseCase,
    private val getInvoices: GetCustomerInvoicesUseCase,
    private val deleteCustomer: DeleteCustomerUseCase,
    private val getLoyaltyConfig: GetLoyaltyConfigUseCase
) : ViewModel() {

    private val customerId: String = checkNotNull(savedStateHandle[ARG_CUSTOMER_ID])

    private val _uiState = MutableStateFlow(
        CustomerDetailUiState(
            canEdit = permissionChecker.has(Permissions.SALE_CREATE),
            canDelete = permissionChecker.has(Permissions.CUSTOMER_MANAGE)
        )
    )
    val uiState: StateFlow<CustomerDetailUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canEdit = permissionChecker.has(Permissions.SALE_CREATE), canDelete = permissionChecker.has(Permissions.CUSTOMER_MANAGE)) }
    }

    private val _uiEffect = Channel<CustomerDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var firstLoadDone = false

    fun onEvent(event: CustomerDetailUiEvent) {
        when (event) {
            CustomerDetailUiEvent.OnScreenResumed -> {
                if (!firstLoadDone) loadLoyalty()
                load(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            CustomerDetailUiEvent.OnRetry -> load(showSpinner = true)
            CustomerDetailUiEvent.OnLoadMoreInvoices -> loadInvoices(reset = false)
            CustomerDetailUiEvent.OnDeleteClick ->
                if (_uiState.value.canDelete) _uiState.update { it.copy(confirmDelete = true) }
            CustomerDetailUiEvent.OnConfirmDelete -> delete()
            CustomerDetailUiEvent.OnDismissDialog ->
                if (!_uiState.value.isDeleting) _uiState.update { it.copy(confirmDelete = false) }
        }
    }

    private fun loadLoyalty() {
        viewModelScope.launch {
            val result = getLoyaltyConfig()
            if (result is AppResult.Success) _uiState.update { it.copy(loyalty = result.data) }
        }
    }

    private fun load(showSpinner: Boolean) {
        viewModelScope.launch {
            if (showSpinner) _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getCustomer(customerId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, detail = result.data, loadError = null) }
                    loadInvoices(reset = true)
                }
                is AppResult.Failure -> _uiState.update {
                    if (it.detail == null) it.copy(isLoading = false, loadError = result.error.message)
                    else it.copy(isLoading = false)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadInvoices(reset: Boolean) {
        val state = _uiState.value
        val cursor = if (reset) null else state.invoicesNextCursor ?: return
        if (!reset && state.isLoadingMoreInvoices) return
        viewModelScope.launch {
            if (!reset) _uiState.update { it.copy(isLoadingMoreInvoices = true) }
            when (val result = getInvoices(customerId, cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        invoices = if (reset) result.data.items else it.invoices + result.data.items,
                        invoicesNextCursor = result.data.nextCursor,
                        invoicesLoaded = true,
                        isLoadingMoreInvoices = false
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMoreInvoices = false, invoicesLoaded = true) }
                    _uiEffect.send(CustomerDetailUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun delete() {
        val state = _uiState.value
        if (state.isDeleting || !state.canDelete) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            when (val result = deleteCustomer(customerId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isDeleting = false, confirmDelete = false) }
                    _uiEffect.send(CustomerDetailUiEffect.Deleted)
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isDeleting = false, confirmDelete = false) }
                    _uiEffect.send(CustomerDetailUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}

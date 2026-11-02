package com.pos.tax.reconciliation.ui.feature.suppliers.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.supplier.DeleteSupplierUseCase
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSupplierUseCase
import com.pos.tax.reconciliation.ui.feature.suppliers.ARG_SUPPLIER_ID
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
class SupplierDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getSupplier: GetSupplierUseCase,
    private val deleteSupplier: DeleteSupplierUseCase
) : ViewModel() {

    private val supplierId: String = checkNotNull(savedStateHandle.get<String>(ARG_SUPPLIER_ID))

    private val _uiState = MutableStateFlow(
        SupplierDetailUiState(
            canEdit = permissionChecker.has(Permissions.IMPORT_CREATE),
            canDelete = permissionChecker.has(Permissions.IMPORT_CREATE),
            canOpenDebt = permissionChecker.has(Permissions.DEBT_PAY)
        )
    )
    val uiState: StateFlow<SupplierDetailUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canEdit = permissionChecker.has(Permissions.IMPORT_CREATE), canDelete = permissionChecker.has(Permissions.IMPORT_CREATE), canOpenDebt = permissionChecker.has(Permissions.DEBT_PAY)) }
    }

    private val _uiEffect = Channel<SupplierDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var firstLoadDone = false

    fun onEvent(event: SupplierDetailUiEvent) {
        when (event) {
            // Quay lại từ form sửa thì tải lại để thấy thay đổi.
            SupplierDetailUiEvent.OnScreenResumed -> {
                load(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            SupplierDetailUiEvent.OnRetry -> load(showSpinner = true)
            SupplierDetailUiEvent.OnDeleteClick ->
                if (_uiState.value.canDelete) _uiState.update { it.copy(confirmDelete = true) }
            SupplierDetailUiEvent.OnConfirmDelete -> delete()
            SupplierDetailUiEvent.OnDismissDialog ->
                if (!_uiState.value.isDeleting) _uiState.update { it.copy(confirmDelete = false) }
        }
    }

    private fun load(showSpinner: Boolean) {
        viewModelScope.launch {
            if (showSpinner) _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getSupplier(supplierId)) {
                is AppResult.Success ->
                    _uiState.update { it.copy(isLoading = false, detail = result.data, loadError = null) }
                is AppResult.Failure -> _uiState.update {
                    if (it.detail == null) it.copy(isLoading = false, loadError = result.error.message)
                    else it.copy(isLoading = false)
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
            when (val result = deleteSupplier(supplierId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isDeleting = false, confirmDelete = false) }
                    _uiEffect.send(SupplierDetailUiEffect.Deleted)
                }
                is AppResult.Failure -> {
                    // SUPPLIER_HAS_DEBT / SUPPLIER_HAS_RECEIPTS: máy chủ đã nói rõ lý do và hướng xử lý.
                    _uiState.update { it.copy(isDeleting = false, confirmDelete = false) }
                    _uiEffect.send(SupplierDetailUiEffect.ShowToast(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}

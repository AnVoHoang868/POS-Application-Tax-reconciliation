package com.pos.tax.reconciliation.ui.feature.products.scanner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.product.GetProductByBarcodeUseCase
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
class ScannerViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getByBarcode: GetProductByBarcodeUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ScannerUiState(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE))
    )
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE)) }
    }

    private val _uiEffect = Channel<ScannerUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    fun lookup(barcode: String) {
        if (_uiState.value.isSearching) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, notFoundBarcode = null, errorMessage = null) }
            when (val result = getByBarcode(barcode)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSearching = false) }
                    _uiEffect.send(ScannerUiEffect.OpenProduct(result.data.id))
                }
                is AppResult.Failure -> {
                    val notFound = result.error.apiCode == "PRODUCT_NOT_FOUND" ||
                        (result.error as? com.pos.tax.reconciliation.core.result.AppError.Api)?.httpStatus == 404
                    _uiState.update {
                        if (notFound) it.copy(isSearching = false, notFoundBarcode = barcode)
                        else it.copy(isSearching = false, errorMessage = result.error.message)
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Cho phép quét tiếp sau khi báo "chưa có" hoặc lỗi. */
    fun resetScan() {
        _uiState.update { it.copy(notFoundBarcode = null, errorMessage = null) }
    }
}

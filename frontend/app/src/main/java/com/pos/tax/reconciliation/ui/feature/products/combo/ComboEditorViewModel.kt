package com.pos.tax.reconciliation.ui.feature.products.combo

import com.pos.tax.reconciliation.core.result.displayMessage
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.product.ComboComponentInput
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.product.GetProductUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductsUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SetComboUseCase
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.feature.products.parseQuantity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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

const val ARG_COMBO_PRODUCT_ID = "productId"

@HiltViewModel
class ComboEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val getProduct: GetProductUseCase,
    private val getProducts: GetProductsUseCase,
    private val setCombo: SetComboUseCase
) : ViewModel() {

    private val comboId: String = checkNotNull(savedStateHandle[ARG_COMBO_PRODUCT_ID])

    private val _uiState = MutableStateFlow(
        ComboEditorUiState(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE))
    )
    val uiState: StateFlow<ComboEditorUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE)) }
    }

    private val _uiEffect = Channel<ComboEditorUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var searchJob: Job? = null

    init {
        load()
    }

    fun onEvent(event: ComboEditorUiEvent) {
        when (event) {
            ComboEditorUiEvent.OnRetryLoad -> load()
            ComboEditorUiEvent.OnOpenPicker -> {
                _uiState.update { it.copy(pickerOpen = true, pickerQuery = "") }
                search("")
            }
            ComboEditorUiEvent.OnClosePicker -> _uiState.update { it.copy(pickerOpen = false) }
            is ComboEditorUiEvent.OnPickerQueryChanged -> {
                _uiState.update { it.copy(pickerQuery = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(300)
                    search(event.value)
                }
            }
            is ComboEditorUiEvent.OnPickProduct -> addRow(event.product)
            is ComboEditorUiEvent.OnQuantityChanged -> _uiState.update { s ->
                s.copy(rows = s.rows.map {
                    if (it.productId == event.productId) it.copy(
                        quantityText = event.value.filter { c -> c.isDigit() || c == '.' || c == ',' },
                        quantityError = null
                    ) else it
                })
            }
            is ComboEditorUiEvent.OnRemoveRow -> _uiState.update { s ->
                s.copy(rows = s.rows.filterNot { it.productId == event.productId })
            }
            ComboEditorUiEvent.OnSave -> save()
        }
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getProduct(comboId)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        comboName = result.data.name,
                        rows = result.data.components.map { c ->
                            ComboRow(c.productId, c.name, c.sku, formatQuantity(c.quantity), imageUrl = c.imageUrl)
                        }
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun search(query: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(pickerLoading = true) }
            val filter = ProductFilter(query = query, includeStopSelling = false)
            when (val result = getProducts(filter, null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        pickerLoading = false,
                        // Combo không chứa combo khác và không tự chứa chính nó (COMBO_INVALID_COMPONENT).
                        pickerResults = result.data.items.filter { p -> p.productType != ProductType.COMBO && p.id != comboId }
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(pickerLoading = false) }
                    _uiEffect.trySend(ComboEditorUiEffect.ShowToast(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun addRow(product: Product) {
        _uiState.update { s ->
            if (s.rows.any { it.productId == product.id }) s.copy(pickerOpen = false)
            else s.copy(
                pickerOpen = false,
                rows = s.rows + ComboRow(product.id, product.name, product.sku, "1", imageUrl = product.primaryImageUrl)
            )
        }
    }

    private fun save() {
        val s = _uiState.value
        if (s.isSaving) return
        if (s.rows.isEmpty()) {
            _uiEffect.trySend(ComboEditorUiEffect.ShowToast(context.getString(R.string.m2_combo_error_empty)))
            return
        }
        val checked = s.rows.map { row ->
            val q = parseQuantity(row.quantityText)
            row.copy(quantityError = if (q == null || q <= 0.0) context.getString(R.string.m2_combo_error_quantity) else null)
        }
        if (checked.any { it.quantityError != null }) {
            _uiState.update { it.copy(rows = checked) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val inputs = checked.map { ComboComponentInput(it.productId, parseQuantity(it.quantityText) ?: 1.0) }
            when (val result = setCombo(comboId, inputs)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(ComboEditorUiEffect.Saved)
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(ComboEditorUiEffect.ShowToast(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.product.GetCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SaveProductUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportLineRules
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tạo nhanh hàng hóa mới ngay trong phiếu nhập: chỉ tên, giá bán, danh mục và theo dõi hạn dùng. */
@HiltViewModel
class QuickAddProductViewModel @Inject constructor(
    private val getCategories: GetCategoriesUseCase,
    private val saveProduct: SaveProductUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(QuickAddProductUiState())
    val uiState: StateFlow<QuickAddProductUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<QuickAddProductUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    /**
     * Mã sản phẩm do app sinh: gửi lại cùng mã và cùng nội dung thì không tạo trùng. Sau một lần thất bại,
     * nội dung đổi thì đổi mã để máy chủ không coi là cùng một yêu cầu khác nội dung.
     */
    private var productId: String = UuidV7.generate()
    private var needsNewId = false

    fun onEvent(event: QuickAddProductUiEvent) {
        if (needsNewId && event !is QuickAddProductUiEvent.OnShown && event !is QuickAddProductUiEvent.OnSubmit) {
            productId = UuidV7.generate()
            needsNewId = false
        }
        when (event) {
            QuickAddProductUiEvent.OnShown -> loadCategories()
            is QuickAddProductUiEvent.OnNameChanged ->
                _uiState.update { it.copy(name = event.value, nameError = null) }
            is QuickAddProductUiEvent.OnPriceChanged -> _uiState.update {
                it.copy(sellingPrice = ImportLineRules.sanitizeMoney(event.value), priceError = null)
            }
            is QuickAddProductUiEvent.OnCategorySelected -> _uiState.update { it.copy(categoryId = event.categoryId) }
            is QuickAddProductUiEvent.OnTrackExpiryChanged -> _uiState.update { it.copy(trackExpiry = event.value) }
            QuickAddProductUiEvent.OnSubmit -> submit()
        }
    }

    private fun loadCategories() {
        if (_uiState.value.categories.isNotEmpty()) return
        viewModelScope.launch {
            // Danh mục chỉ là tùy chọn: lỗi tải thì bỏ qua, vẫn tạo được sản phẩm.
            (getCategories() as? AppResult.Success)?.let { result ->
                _uiState.update { it.copy(categories = result.data.filter { c -> c.isActive }) }
            }
        }
    }

    private fun submit() {
        val state = _uiState.value
        if (state.isSaving) return
        val name = state.name.trim()
        val price = state.sellingPrice.toLongOrNull()
        if (name.isEmpty() || price == null) {
            _uiState.update {
                it.copy(
                    nameError = if (name.isEmpty()) FieldError.Res(R.string.m3i_quick_name_required) else null,
                    priceError = if (price == null) FieldError.Res(R.string.m3i_quick_price_required) else null
                )
            }
            return
        }
        if (price <= 0L) {
            _uiState.update { it.copy(priceError = FieldError.Res(R.string.m3i_quick_price_positive)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val form = ProductForm(
                id = productId,
                name = name,
                productType = ProductType.GOODS,
                sellingPrice = price,
                taxCategoryCode = DEFAULT_TAX_CATEGORY,
                trackExpiry = state.trackExpiry,
                categoryId = state.categoryId
            )
            when (val result = saveProduct(form, isEdit = false)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(QuickAddProductUiEffect.Created(result.data))
                }
                is AppResult.Failure -> {
                    needsNewId = true
                    _uiState.update { it.copy(isSaving = false) }
                    _uiEffect.send(QuickAddProductUiEffect.ShowToast(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val DEFAULT_TAX_CATEGORY = "DISTRIBUTION_GOODS"
    }
}

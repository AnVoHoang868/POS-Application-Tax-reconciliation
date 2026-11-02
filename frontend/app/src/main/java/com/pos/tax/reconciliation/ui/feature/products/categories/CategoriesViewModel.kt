package com.pos.tax.reconciliation.ui.feature.products.categories

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.product.DeleteCategoryUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SaveCategoryUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SetCategoryActiveUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val getCategories: GetCategoriesUseCase,
    private val saveCategory: SaveCategoryUseCase,
    private val setActive: SetCategoryActiveUseCase,
    private val deleteCategory: DeleteCategoryUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CategoriesUiState(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE))
    )
    val uiState: StateFlow<CategoriesUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE)) }
    }

    private val _uiEffect = Channel<CategoriesUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        load()
    }

    fun onEvent(event: CategoriesUiEvent) {
        when (event) {
            CategoriesUiEvent.OnRefresh -> load()
            CategoriesUiEvent.OnAddClick -> _uiState.update { it.copy(form = CategoryFormState()) }
            is CategoriesUiEvent.OnEditClick -> _uiState.update {
                it.copy(
                    form = CategoryFormState(
                        editing = event.category,
                        name = event.category.name,
                        description = event.category.description.orEmpty()
                    )
                )
            }
            is CategoriesUiEvent.OnNameChanged -> updateForm { it.copy(name = event.value, nameError = null) }
            is CategoriesUiEvent.OnDescriptionChanged -> updateForm { it.copy(description = event.value) }
            CategoriesUiEvent.OnSubmitForm -> submit()
            is CategoriesUiEvent.OnToggleActive -> toggleActive(event.category.id, !event.category.isActive)
            is CategoriesUiEvent.OnDeleteClick -> _uiState.update { it.copy(deleting = event.category) }
            CategoriesUiEvent.OnConfirmDelete -> confirmDelete()
            CategoriesUiEvent.OnDismissDialog ->
                if (!_uiState.value.isSubmitting) _uiState.update { it.copy(form = null, deleting = null) }
        }
    }

    private fun updateForm(transform: (CategoryFormState) -> CategoryFormState) {
        _uiState.update { s -> s.form?.let { s.copy(form = transform(it)) } ?: s }
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getCategories()) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, categories = result.data.sortedBy { c -> c.name.lowercase() })
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun submit() {
        val form = _uiState.value.form ?: return
        if (_uiState.value.isSubmitting) return
        if (form.name.isBlank()) {
            updateForm { it.copy(nameError = context.getString(R.string.m2_cat_name_required)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            when (val result = saveCategory(form.editing?.id, form.name, form.description)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false, form = null) }
                    _uiEffect.send(CategoriesUiEffect.ShowToast(context.getString(R.string.m2_cat_saved)))
                    load()
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSubmitting = false) }
                    if (result.error.apiCode == "CATEGORY_NAME_ALREADY_USED") {
                        updateForm { it.copy(nameError = result.error.message) }
                    } else {
                        _uiEffect.send(CategoriesUiEffect.ShowToast(result.error.message))
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun toggleActive(id: String, active: Boolean) {
        viewModelScope.launch {
            when (val result = setActive(id, active)) {
                is AppResult.Success -> load()
                is AppResult.Failure -> _uiEffect.send(CategoriesUiEffect.ShowToast(result.error.message))
                AppResult.Loading -> Unit
            }
        }
    }

    private fun confirmDelete() {
        val target = _uiState.value.deleting ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            when (val result = deleteCategory(target.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false, deleting = null) }
                    _uiEffect.send(CategoriesUiEffect.ShowToast(context.getString(R.string.m2_cat_deleted)))
                    load()
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSubmitting = false, deleting = null) }
                    _uiEffect.send(CategoriesUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}

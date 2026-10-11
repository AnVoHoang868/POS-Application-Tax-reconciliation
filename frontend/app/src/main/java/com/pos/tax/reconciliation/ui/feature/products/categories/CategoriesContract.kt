package com.pos.tax.reconciliation.ui.feature.products.categories

import com.pos.tax.reconciliation.domain.model.product.Category

data class CategoryFormState(
    val editing: Category? = null,
    val name: String = "",
    val description: String = "",
    val nameError: String? = null
)

data class CategoriesUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val categories: List<Category> = emptyList(),
    val canWrite: Boolean = false,
    val form: CategoryFormState? = null,
    val deleting: Category? = null,
    val isSubmitting: Boolean = false
)

sealed interface CategoriesUiEvent {
    data object OnRefresh : CategoriesUiEvent
    data object OnAddClick : CategoriesUiEvent
    data class OnEditClick(val category: Category) : CategoriesUiEvent
    data class OnNameChanged(val value: String) : CategoriesUiEvent
    data class OnDescriptionChanged(val value: String) : CategoriesUiEvent
    data object OnSubmitForm : CategoriesUiEvent
    data class OnToggleActive(val category: Category) : CategoriesUiEvent
    data class OnDeleteClick(val category: Category) : CategoriesUiEvent
    data object OnConfirmDelete : CategoriesUiEvent
    data object OnDismissDialog : CategoriesUiEvent
}

sealed interface CategoriesUiEffect {
    data class ShowToast(val message: String) : CategoriesUiEffect
}

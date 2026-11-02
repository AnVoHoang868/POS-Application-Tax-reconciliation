package com.pos.tax.reconciliation.ui.feature.cashbook.categories

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType

/** Bảng "Thêm danh mục" / "Sửa danh mục" (M9-S5). [editing] null là thêm mới. */
data class CategorySheetState(
    val editing: ExpenseCategory? = null,
    val type: ExpenseType = ExpenseType.EXPENSE,
    val name: String = "",
    val isTaxDeductible: Boolean = false,
    @StringRes val nameError: Int? = null,
    /** Lỗi cấp bảng (mạng, lỗi chung): hiện TRONG bảng. */
    @StringRes val errorRes: Int? = null,
    val isSaving: Boolean = false
) {
    val isEdit: Boolean get() = editing != null

    /** Có đổi gì so với danh mục đang sửa (khi thêm mới: có tên là đủ). */
    val hasChanges: Boolean
        get() = editing?.let { e ->
            name.trim() != e.name || (e.type == ExpenseType.EXPENSE && isTaxDeductible != e.isTaxDeductible)
        } ?: true

    val canSave: Boolean get() = name.trim().isNotEmpty() && hasChanges && !isSaving
}

data class ExpenseCategoriesUiState(
    val type: ExpenseType = ExpenseType.EXPENSE,
    val status: ExpenseCategoryStatus = ExpenseCategoryStatus.ACTIVE,
    val items: List<ExpenseCategory> = emptyList(),
    val isLoading: Boolean = true,
    @StringRes val loadErrorRes: Int? = null,
    val sheet: CategorySheetState? = null,
    /** Danh mục đang chờ xác nhận "Ngừng dùng". */
    val deactivating: ExpenseCategory? = null,
    val isDeactivating: Boolean = false,
    @StringRes val deactivateErrorRes: Int? = null,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    /** can_manage_expense_categories do máy chủ trả; false thì chỉ xem danh sách (không nút Thêm/Sửa/Ngừng dùng). */
    val canManage: Boolean = false
) {
    /** Thêm, sửa, ngừng dùng, dùng lại: cần quyền quản lý danh mục (máy chủ trả), gói còn hiệu lực và có mạng. */
    val writeEnabled: Boolean get() = canManage && !isReadOnly && isOnline
}

sealed interface ExpenseCategoriesUiEvent {
    data object OnRetry : ExpenseCategoriesUiEvent
    data class OnTypeSelected(val type: ExpenseType) : ExpenseCategoriesUiEvent
    data class OnStatusSelected(val status: ExpenseCategoryStatus) : ExpenseCategoriesUiEvent
    /** [type] null = theo mục đang xem. */
    data class OnAddClicked(val type: ExpenseType? = null) : ExpenseCategoriesUiEvent
    data class OnItemClicked(val category: ExpenseCategory) : ExpenseCategoriesUiEvent
    data object OnSheetDismiss : ExpenseCategoriesUiEvent
    data class OnSheetTypeChanged(val type: ExpenseType) : ExpenseCategoriesUiEvent
    data class OnNameChanged(val raw: String) : ExpenseCategoriesUiEvent
    data class OnTaxChanged(val value: Boolean) : ExpenseCategoriesUiEvent
    data object OnSave : ExpenseCategoriesUiEvent
    data object OnDeactivateClicked : ExpenseCategoriesUiEvent
    data object OnDeactivateConfirm : ExpenseCategoriesUiEvent
    data object OnDeactivateDismiss : ExpenseCategoriesUiEvent
    data object OnReactivate : ExpenseCategoriesUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ExpenseCategoriesUiEvent
}

sealed interface ExpenseCategoriesUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int, val arg: String? = null) : ExpenseCategoriesUiEffect

    /** Tạo từ form lập phiếu (có `createType`): trả id về S2 và quay lại. */
    data class ReturnCreated(val categoryId: String) : ExpenseCategoriesUiEffect

    data object Close : ExpenseCategoriesUiEffect
}

package com.pos.tax.reconciliation.ui.feature.suppliers.form

import com.pos.tax.reconciliation.ui.common.FieldError

data class SupplierFormUiState(
    val isEdit: Boolean = false,
    /** import.create: được tạo và sửa nhà cung cấp. */
    val canWrite: Boolean = false,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val isSaving: Boolean = false,
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val note: String = "",
    val isActive: Boolean = true,
    val nameError: FieldError? = null,
    val phoneError: FieldError? = null,
    val emailError: FieldError? = null
) {
    /** Nút Lưu chỉ bật khi dữ liệu hợp lệ (UIRule 3.3). */
    val canSubmit: Boolean
        get() = canWrite && !isSaving && !isLoading &&
            name.isNotBlank() && nameError == null && phoneError == null && emailError == null
}

package com.pos.tax.reconciliation.ui.feature.customers

import com.pos.tax.reconciliation.ui.common.FieldError

const val NAME_MAX_LENGTH = 255
const val PHONE_MAX_LENGTH = 15
const val EMAIL_MAX_LENGTH = 255
const val ADDRESS_MAX_LENGTH = 500
const val NOTE_MAX_LENGTH = 2000

data class CustomerFormUiState(
    val isEdit: Boolean = false,
    /** sale.create: được tạo và sửa khách hàng. */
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

sealed interface CustomerFormUiEvent {
    data object OnRetryLoad : CustomerFormUiEvent
    data class OnNameChanged(val value: String) : CustomerFormUiEvent
    data class OnPhoneChanged(val value: String) : CustomerFormUiEvent
    data class OnEmailChanged(val value: String) : CustomerFormUiEvent
    data class OnAddressChanged(val value: String) : CustomerFormUiEvent
    data class OnNoteChanged(val value: String) : CustomerFormUiEvent
    data class OnActiveChanged(val value: Boolean) : CustomerFormUiEvent
    data object OnSubmit : CustomerFormUiEvent
}

sealed interface CustomerFormUiEffect {
    data class ShowToast(val message: String) : CustomerFormUiEffect
    data class Saved(val customerId: String) : CustomerFormUiEffect
}

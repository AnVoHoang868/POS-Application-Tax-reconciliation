package com.pos.tax.reconciliation.ui.feature.auth.changepassword

data class ChangePasswordUiState(
    val currentPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val currentError: String? = null,
    val newError: String? = null,
    val confirmError: String? = null
)

sealed interface ChangePasswordUiEvent {
    data class OnCurrentChanged(val value: String) : ChangePasswordUiEvent
    data class OnNewChanged(val value: String) : ChangePasswordUiEvent
    data class OnConfirmChanged(val value: String) : ChangePasswordUiEvent
    data object OnToggleVisibility : ChangePasswordUiEvent
    data object OnSubmit : ChangePasswordUiEvent
}

sealed interface ChangePasswordUiEffect {
    data object Success : ChangePasswordUiEffect
    data class ShowToast(val message: String) : ChangePasswordUiEffect
}

package com.pos.tax.reconciliation.ui.feature.auth.activate

data class ActivateAccountUiState(
    val token: String = "",
    val fullName: String = "",
    val newPassword: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val tokenError: String? = null,
    val passwordError: String? = null
)

sealed interface ActivateAccountUiEvent {
    data class OnTokenChanged(val value: String) : ActivateAccountUiEvent
    data class OnFullNameChanged(val value: String) : ActivateAccountUiEvent
    data class OnNewPasswordChanged(val value: String) : ActivateAccountUiEvent
    data object OnTogglePasswordVisibility : ActivateAccountUiEvent
    data object OnSubmitClick : ActivateAccountUiEvent
    data object OnNavigateToLogin : ActivateAccountUiEvent
}

sealed interface ActivateAccountUiEffect {
    data object Success : ActivateAccountUiEffect
    data class ShowToast(val message: String) : ActivateAccountUiEffect
    data object NavigateToLogin : ActivateAccountUiEffect
}

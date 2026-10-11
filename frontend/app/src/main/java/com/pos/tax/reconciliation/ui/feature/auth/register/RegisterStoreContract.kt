package com.pos.tax.reconciliation.ui.feature.auth.register

data class RegisterStoreUiState(
    val storeName: String = "",
    val taxCode: String = "",
    val phone: String = "",
    val adminName: String = "",
    val adminEmail: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val storeNameError: String? = null,
    val phoneError: String? = null,
    val adminEmailError: String? = null,
    val passwordError: String? = null
)

sealed interface RegisterStoreUiEvent {
    data class OnStoreNameChanged(val value: String) : RegisterStoreUiEvent
    data class OnTaxCodeChanged(val value: String) : RegisterStoreUiEvent
    data class OnPhoneChanged(val value: String) : RegisterStoreUiEvent
    data class OnAdminNameChanged(val value: String) : RegisterStoreUiEvent
    data class OnAdminEmailChanged(val value: String) : RegisterStoreUiEvent
    data class OnPasswordChanged(val value: String) : RegisterStoreUiEvent
    data object OnTogglePasswordVisibility : RegisterStoreUiEvent
    data object OnSubmitClick : RegisterStoreUiEvent
    data object OnNavigateToLogin : RegisterStoreUiEvent
}

sealed interface RegisterStoreUiEffect {
    data object Success : RegisterStoreUiEffect
    data class ShowToast(val message: String) : RegisterStoreUiEffect
    data object NavigateToLogin : RegisterStoreUiEffect
}

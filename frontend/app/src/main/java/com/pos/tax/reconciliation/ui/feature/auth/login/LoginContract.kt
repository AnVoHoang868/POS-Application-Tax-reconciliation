package com.pos.tax.reconciliation.ui.feature.auth.login

import com.pos.tax.reconciliation.domain.model.auth.UserSession

data class LoginUiState(
    val usernameOrEmail: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val usernameError: String? = null,
    val passwordError: String? = null
)

sealed interface LoginUiEvent {
    data class OnUsernameChanged(val value: String) : LoginUiEvent
    data class OnPasswordChanged(val value: String) : LoginUiEvent
    data object OnTogglePasswordVisibility : LoginUiEvent
    data object OnLoginClick : LoginUiEvent
    data object OnNavigateToRegisterStore : LoginUiEvent
    data object OnNavigateToActivateAccount : LoginUiEvent
}

sealed interface LoginUiEffect {
    data class Success(val userSession: UserSession) : LoginUiEffect
    data class ShowToast(val message: String) : LoginUiEffect
    data object NavigateToRegisterStore : LoginUiEffect
    data object NavigateToActivateAccount : LoginUiEffect
}

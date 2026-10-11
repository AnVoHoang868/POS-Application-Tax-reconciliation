package com.pos.tax.reconciliation.ui.feature.auth.login

import com.pos.tax.reconciliation.domain.model.auth.UserSession

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val emailError: String? = null,
    val passwordError: String? = null,
    /** Lỗi cấp biểu mẫu từ máy chủ (sai mật khẩu, tài khoản bị khóa...), hiện trong form chứ không dùng Toast. */
    val formError: String? = null
)

sealed interface LoginUiEvent {
    data class OnEmailChanged(val value: String) : LoginUiEvent
    data class OnPasswordChanged(val value: String) : LoginUiEvent
    data object OnTogglePasswordVisibility : LoginUiEvent
    data object OnLoginClick : LoginUiEvent
    data object OnNavigateToRegisterStore : LoginUiEvent
}

sealed interface LoginUiEffect {
    data class Success(val userSession: UserSession) : LoginUiEffect
    data object NavigateToRegisterStore : LoginUiEffect
}

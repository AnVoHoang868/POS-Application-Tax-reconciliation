package com.pos.tax.reconciliation.ui.feature.auth.forgot

data class ForgotPasswordUiState(
    val email: String = "",
    val emailError: String? = null,
    val isLoading: Boolean = false
)

sealed interface ForgotPasswordUiEvent {
    data class OnEmailChanged(val value: String) : ForgotPasswordUiEvent
    data object OnSubmitClick : ForgotPasswordUiEvent
    data object OnBackClick : ForgotPasswordUiEvent
}

sealed interface ForgotPasswordUiEffect {
    data class ShowMessage(val message: String) : ForgotPasswordUiEffect
    data object NavigateBack : ForgotPasswordUiEffect
}

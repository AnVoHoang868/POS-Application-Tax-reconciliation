package com.pos.tax.reconciliation.ui.feature.splash

data class SplashUiState(
    val isLoading: Boolean = true
)

sealed interface SplashUiEvent {
    data object OnCheckSession : SplashUiEvent
}

sealed interface SplashUiEffect {
    data object NavigateToDashboard : SplashUiEffect
    data object NavigateToLogin : SplashUiEffect
    data object NavigateToChangePassword : SplashUiEffect
}

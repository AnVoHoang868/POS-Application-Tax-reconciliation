package com.pos.tax.reconciliation.ui.feature.splash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val getCurrentUserUseCase: GetCurrentUserUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(SplashUiState())
    val uiState: StateFlow<SplashUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<SplashUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        checkSession()
    }

    fun onEvent(event: SplashUiEvent) {
        when (event) {
            SplashUiEvent.OnCheckSession -> checkSession()
        }
    }

    private fun checkSession() {
        viewModelScope.launch {
            // Delay for splash branding transition
            delay(1200)

            getCurrentUserUseCase()
                .onSuccess { profile ->
                    _uiEffect.send(
                        if (profile.mustChangePassword) SplashUiEffect.NavigateToChangePassword
                        else SplashUiEffect.NavigateToDashboard
                    )
                }
                .onFailure {
                    _uiEffect.send(SplashUiEffect.NavigateToLogin)
                }
        }
    }
}

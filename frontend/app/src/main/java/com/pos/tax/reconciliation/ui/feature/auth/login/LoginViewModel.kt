package com.pos.tax.reconciliation.ui.feature.auth.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.usecase.auth.LoginUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginUseCase: LoginUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<LoginUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: LoginUiEvent) {
        when (event) {
            is LoginUiEvent.OnUsernameChanged -> {
                _uiState.update { it.copy(usernameOrEmail = event.value, usernameError = null) }
            }
            is LoginUiEvent.OnPasswordChanged -> {
                _uiState.update { it.copy(password = event.value, passwordError = null) }
            }
            LoginUiEvent.OnTogglePasswordVisibility -> {
                _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            }
            LoginUiEvent.OnLoginClick -> {
                performLogin()
            }
            LoginUiEvent.OnNavigateToRegisterStore -> {
                viewModelScope.launch {
                    _uiEffect.send(LoginUiEffect.NavigateToRegisterStore)
                }
            }
            LoginUiEvent.OnNavigateToActivateAccount -> {
                viewModelScope.launch {
                    _uiEffect.send(LoginUiEffect.NavigateToActivateAccount)
                }
            }
        }
    }

    private fun performLogin() {
        val currentState = _uiState.value
        val username = currentState.usernameOrEmail.trim()
        val password = currentState.password.trim()

        var hasError = false
        if (username.isEmpty()) {
            _uiState.update { it.copy(usernameError = "Vui lòng nhập tên đăng nhập hoặc email") }
            hasError = true
        }
        if (password.isEmpty()) {
            _uiState.update { it.copy(passwordError = "Vui lòng nhập mật khẩu") }
            hasError = true
        }
        if (hasError) return

        _uiState.update { it.copy(isLoading = true) }

        viewModelScope.launch {
            val params = LoginParams(usernameOrPhone = username, password = password)
            loginUseCase(params)
                .onSuccess { session ->
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(LoginUiEffect.Success(session))
                }
                .onFailure { throwable ->
                    _uiState.update { it.copy(isLoading = false) }
                    val message = throwable.message ?: "Đăng nhập thất bại. Vui lòng kiểm tra lại thông tin."
                    _uiEffect.send(LoginUiEffect.ShowToast(message))
                }
        }
    }
}
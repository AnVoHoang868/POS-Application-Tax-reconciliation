package com.pos.tax.reconciliation.ui.feature.auth.login

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.usecase.auth.LoginUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
    private val loginUseCase: LoginUseCase,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<LoginUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: LoginUiEvent) {
        when (event) {
            is LoginUiEvent.OnEmailChanged ->
                _uiState.update { it.copy(email = event.value, emailError = null, formError = null) }
            is LoginUiEvent.OnPasswordChanged ->
                _uiState.update { it.copy(password = event.value, passwordError = null, formError = null) }
            LoginUiEvent.OnTogglePasswordVisibility ->
                _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            LoginUiEvent.OnLoginClick -> performLogin()
            LoginUiEvent.OnNavigateToRegisterStore ->
                viewModelScope.launch { _uiEffect.send(LoginUiEffect.NavigateToRegisterStore) }
        }
    }

    private fun performLogin() {
        val state = _uiState.value
        if (state.isLoading) return
        val email = state.email.trim()
        val password = state.password

        val emailError = when {
            email.isEmpty() -> context.getString(R.string.m1_login_error_email_required)
            !Validators.isValidEmail(email) -> context.getString(R.string.m1_login_error_email_invalid)
            else -> null
        }
        val passwordError = if (password.isEmpty()) {
            context.getString(R.string.m1_login_error_password_required)
        } else null
        if (emailError != null || passwordError != null) {
            _uiState.update { it.copy(emailError = emailError, passwordError = passwordError, formError = null) }
            return
        }

        _uiState.update { it.copy(isLoading = true, formError = null) }
        viewModelScope.launch {
            when (val result = loginUseCase(LoginParams(email = email, password = password))) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(LoginUiEffect.Success(result.data))
                }
                // Lỗi hiện ngay trong form (UIRule 3.3), không dùng Toast.
                is AppResult.Failure ->
                    _uiState.update { it.copy(isLoading = false, formError = result.error.message) }
                is AppResult.Loading -> Unit
            }
        }
    }
}

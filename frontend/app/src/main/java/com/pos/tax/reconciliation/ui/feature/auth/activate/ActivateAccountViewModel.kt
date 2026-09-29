package com.pos.tax.reconciliation.ui.feature.auth.activate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.model.auth.ActivateAccountParams
import com.pos.tax.reconciliation.domain.usecase.auth.ActivateAccountUseCase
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
class ActivateAccountViewModel @Inject constructor(
    private val activateAccountUseCase: ActivateAccountUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ActivateAccountUiState())
    val uiState: StateFlow<ActivateAccountUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ActivateAccountUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: ActivateAccountUiEvent) {
        when (event) {
            is ActivateAccountUiEvent.OnTokenChanged -> _uiState.update { it.copy(token = event.value, tokenError = null) }
            is ActivateAccountUiEvent.OnFullNameChanged -> _uiState.update { it.copy(fullName = event.value) }
            is ActivateAccountUiEvent.OnNewPasswordChanged -> _uiState.update { it.copy(newPassword = event.value, passwordError = null) }
            ActivateAccountUiEvent.OnTogglePasswordVisibility -> _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            ActivateAccountUiEvent.OnSubmitClick -> submitActivation()
            ActivateAccountUiEvent.OnNavigateToLogin -> viewModelScope.launch { _uiEffect.send(
                ActivateAccountUiEffect.NavigateToLogin) }
        }
    }

    private fun submitActivation() {
        val currentState = _uiState.value
        var hasError = false

        if (currentState.token.trim().isEmpty()) {
            _uiState.update { it.copy(tokenError = "Vui lòng nhập mã kích hoạt") }
            hasError = true
        }
        if (currentState.newPassword.trim().isEmpty()) {
            _uiState.update { it.copy(passwordError = "Vui lòng nhập mật khẩu mới") }
            hasError = true
        }
        if (hasError) return

        _uiState.update { it.copy(isLoading = true) }

        viewModelScope.launch {
            val params = ActivateAccountParams(
                usernameOrPhone = currentState.fullName.trim().ifEmpty { "user" },
                activationToken = currentState.token.trim(),
                newPassword = currentState.newPassword.trim()
            )

            activateAccountUseCase(params)
                .onSuccess {
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(ActivateAccountUiEffect.Success)
                }
                .onFailure { throwable ->
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(ActivateAccountUiEffect.ShowToast(throwable.message ?: "Kích hoạt tài khoản thất bại"))
                }
        }
    }
}
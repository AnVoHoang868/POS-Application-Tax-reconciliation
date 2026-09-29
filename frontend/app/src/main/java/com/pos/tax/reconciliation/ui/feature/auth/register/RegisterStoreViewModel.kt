package com.pos.tax.reconciliation.ui.feature.auth.register

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.model.auth.PublicRegisterParams
import com.pos.tax.reconciliation.domain.usecase.auth.RegisterStoreUseCase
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
class RegisterStoreViewModel @Inject constructor(
    private val registerStoreUseCase: RegisterStoreUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(RegisterStoreUiState())
    val uiState: StateFlow<RegisterStoreUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<RegisterStoreUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: RegisterStoreUiEvent) {
        when (event) {
            is RegisterStoreUiEvent.OnStoreNameChanged -> _uiState.update { it.copy(storeName = event.value, storeNameError = null) }
            is RegisterStoreUiEvent.OnTaxCodeChanged -> _uiState.update { it.copy(taxCode = event.value) }
            is RegisterStoreUiEvent.OnPhoneChanged -> _uiState.update { it.copy(phone = event.value) }
            is RegisterStoreUiEvent.OnAdminNameChanged -> _uiState.update { it.copy(adminName = event.value) }
            is RegisterStoreUiEvent.OnAdminEmailChanged -> _uiState.update { it.copy(adminEmail = event.value, adminEmailError = null) }
            is RegisterStoreUiEvent.OnPasswordChanged -> _uiState.update { it.copy(password = event.value, passwordError = null) }
            RegisterStoreUiEvent.OnTogglePasswordVisibility -> _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            RegisterStoreUiEvent.OnSubmitClick -> submitRegister()
            RegisterStoreUiEvent.OnNavigateToLogin -> viewModelScope.launch { _uiEffect.send(
                RegisterStoreUiEffect.NavigateToLogin) }
        }
    }

    private fun submitRegister() {
        val currentState = _uiState.value
        var hasError = false

        if (currentState.storeName.trim().isEmpty()) {
            _uiState.update { it.copy(storeNameError = "Vui lòng nhập tên cửa hàng") }
            hasError = true
        }
        if (currentState.adminEmail.trim().isEmpty()) {
            _uiState.update { it.copy(adminEmailError = "Vui lòng nhập email quản trị") }
            hasError = true
        }
        if (currentState.password.trim().isEmpty()) {
            _uiState.update { it.copy(passwordError = "Vui lòng nhập mật khẩu") }
            hasError = true
        }
        if (hasError) return

        _uiState.update { it.copy(isLoading = true) }

        viewModelScope.launch {
            val params = PublicRegisterParams(
                fullName = currentState.adminName.trim().ifEmpty { currentState.storeName.trim() },
                username = currentState.adminEmail.trim(),
                password = currentState.password.trim(),
                phoneNumber = currentState.phone.trim().ifEmpty { null },
                email = currentState.adminEmail.trim(),
                storeName = currentState.storeName.trim()
            )

            registerStoreUseCase(params)
                .onSuccess {
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(RegisterStoreUiEffect.Success)
                }
                .onFailure { throwable ->
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(RegisterStoreUiEffect.ShowToast(throwable.message ?: "Đăng ký thất bại"))
                }
        }
    }
}
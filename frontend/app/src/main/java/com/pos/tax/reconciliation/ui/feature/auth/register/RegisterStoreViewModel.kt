package com.pos.tax.reconciliation.ui.feature.auth.register

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.model.auth.RegisterStoreParams
import com.pos.tax.reconciliation.domain.usecase.auth.RegisterStoreUseCase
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
class RegisterStoreViewModel @Inject constructor(
    private val registerStoreUseCase: RegisterStoreUseCase,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(RegisterStoreUiState())
    val uiState: StateFlow<RegisterStoreUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<RegisterStoreUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: RegisterStoreUiEvent) {
        when (event) {
            is RegisterStoreUiEvent.OnStoreNameChanged ->
                _uiState.update { it.copy(storeName = event.value, storeNameError = null) }
            is RegisterStoreUiEvent.OnTaxCodeChanged -> _uiState.update { it.copy(taxCode = event.value) }
            is RegisterStoreUiEvent.OnPhoneChanged ->
                _uiState.update { it.copy(phone = event.value, phoneError = null) }
            is RegisterStoreUiEvent.OnAdminNameChanged -> _uiState.update { it.copy(adminName = event.value) }
            is RegisterStoreUiEvent.OnAdminEmailChanged ->
                _uiState.update { it.copy(adminEmail = event.value, adminEmailError = null) }
            is RegisterStoreUiEvent.OnPasswordChanged ->
                _uiState.update { it.copy(password = event.value, passwordError = null) }
            RegisterStoreUiEvent.OnTogglePasswordVisibility ->
                _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            RegisterStoreUiEvent.OnSubmitClick -> submitRegister()
            RegisterStoreUiEvent.OnNavigateToLogin ->
                viewModelScope.launch { _uiEffect.send(RegisterStoreUiEffect.NavigateToLogin) }
        }
    }

    private fun submitRegister() {
        val s = _uiState.value
        if (s.isLoading) return

        val storeName = s.storeName.trim()
        val email = s.adminEmail.trim()
        val phone = s.phone.trim()

        val storeNameError = if (storeName.isEmpty()) context.getString(R.string.m1_register_error_store_required) else null
        val emailError = when {
            email.isEmpty() -> context.getString(R.string.m1_register_error_email_required)
            !Validators.isValidEmail(email) -> context.getString(R.string.m1_login_error_email_invalid)
            else -> null
        }
        val passwordError = if (!Validators.isStrongPassword(s.password)) {
            context.getString(R.string.m1_password_rule_hint)
        } else null

        val phoneError = if (phone.isNotEmpty() && !Validators.isValidPhone(phone)) {
            context.getString(R.string.m1_error_phone_invalid)
        } else null

        if (storeNameError != null || emailError != null || passwordError != null || phoneError != null) {
            _uiState.update {
                it.copy(
                    storeNameError = storeNameError,
                    adminEmailError = emailError,
                    passwordError = passwordError,
                    phoneError = phoneError
                )
            }
            return
        }

        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val params = RegisterStoreParams(
                storeName = storeName,
                adminName = s.adminName.trim().ifEmpty { storeName },
                email = email,
                password = s.password,
                taxCode = s.taxCode.trim().ifEmpty { null },
                phone = phone.ifEmpty { null }
            )
            when (val result = registerStoreUseCase(params)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(RegisterStoreUiEffect.Success)
                }
                is AppResult.Failure -> {
                    val error = result.error
                    _uiState.update {
                        when ((error as? AppError.Api)?.code) {
                            "EMAIL_ALREADY_USED" -> it.copy(isLoading = false, adminEmailError = error.message)
                            "PASSWORD_WEAK" -> it.copy(isLoading = false, passwordError = error.message)
                            else -> it.copy(isLoading = false)
                        }
                    }
                    val inline = (error as? AppError.Api)?.code in setOf("EMAIL_ALREADY_USED", "PASSWORD_WEAK")
                    if (!inline) _uiEffect.send(RegisterStoreUiEffect.ShowToast(error.message))
                }
                is AppResult.Loading -> Unit
            }
        }
    }
}

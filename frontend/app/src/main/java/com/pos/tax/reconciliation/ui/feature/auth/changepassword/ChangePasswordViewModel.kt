package com.pos.tax.reconciliation.ui.feature.auth.changepassword

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.model.auth.ChangePasswordParams
import com.pos.tax.reconciliation.domain.usecase.auth.ChangePasswordUseCase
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
class ChangePasswordViewModel @Inject constructor(
    private val changePasswordUseCase: ChangePasswordUseCase,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChangePasswordUiState())
    val uiState: StateFlow<ChangePasswordUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ChangePasswordUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: ChangePasswordUiEvent) {
        when (event) {
            is ChangePasswordUiEvent.OnCurrentChanged ->
                _uiState.update { it.copy(currentPassword = event.value, currentError = null) }
            is ChangePasswordUiEvent.OnNewChanged ->
                _uiState.update { it.copy(newPassword = event.value, newError = null) }
            is ChangePasswordUiEvent.OnConfirmChanged ->
                _uiState.update { it.copy(confirmPassword = event.value, confirmError = null) }
            ChangePasswordUiEvent.OnToggleVisibility ->
                _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            ChangePasswordUiEvent.OnSubmit -> submit()
        }
    }

    private fun submit() {
        val s = _uiState.value
        if (s.isLoading) return

        val currentError = if (s.currentPassword.isEmpty()) context.getString(R.string.m1_cp_error_current_required) else null
        val newError = when {
            !Validators.isStrongPassword(s.newPassword) -> context.getString(R.string.m1_password_rule_hint)
            s.newPassword == s.currentPassword -> context.getString(R.string.m1_cp_error_same)
            else -> null
        }
        val confirmError = if (s.confirmPassword != s.newPassword) context.getString(R.string.m1_cp_error_mismatch) else null

        if (currentError != null || newError != null || confirmError != null) {
            _uiState.update { it.copy(currentError = currentError, newError = newError, confirmError = confirmError) }
            return
        }

        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            when (val result = changePasswordUseCase(ChangePasswordParams(s.currentPassword, s.newPassword))) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(ChangePasswordUiEffect.Success)
                }
                is AppResult.Failure -> {
                    val error = result.error
                    val code = (error as? AppError.Api)?.code
                    _uiState.update {
                        when (code) {
                            "AUTH_INVALID_CREDENTIALS" -> it.copy(isLoading = false, currentError = error.message)
                            "PASSWORD_WEAK" -> it.copy(isLoading = false, newError = error.message)
                            else -> it.copy(isLoading = false)
                        }
                    }
                    if (code != "AUTH_INVALID_CREDENTIALS" && code != "PASSWORD_WEAK") {
                        _uiEffect.send(ChangePasswordUiEffect.ShowToast(error.message))
                    }
                }
                is AppResult.Loading -> Unit
            }
        }
    }
}

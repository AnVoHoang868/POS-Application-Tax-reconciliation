package com.pos.tax.reconciliation.ui.feature.auth.forgot

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.usecase.auth.RequestPasswordResetUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.ResetPasswordUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Mã lỗi của máy chủ khi mã sai, hết hạn hoặc quá số lần thử. */
internal const val RESET_CODE_INVALID = "AUTH_RESET_CODE_INVALID"
private const val PASSWORD_WEAK = "PASSWORD_WEAK"

/**
 * Màn quên mật khẩu dành cho chủ cửa hàng: nhập email nhận mã 6 số, rồi nhập mã và mật khẩu mới.
 * Máy chủ luôn báo đã gửi dù email có tồn tại hay không, nên app chuyển sang bước nhập mã trong mọi trường hợp.
 */
@HiltViewModel
class ForgotPasswordViewModel @Inject constructor(
    private val requestPasswordReset: RequestPasswordResetUseCase,
    private val resetPassword: ResetPasswordUseCase,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(ForgotPasswordUiState())
    val uiState: StateFlow<ForgotPasswordUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ForgotPasswordUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    private var cooldownJob: Job? = null

    fun onEvent(event: ForgotPasswordUiEvent) {
        when (event) {
            is ForgotPasswordUiEvent.OnEmailChanged ->
                _uiState.update { it.copy(email = event.value, emailError = null) }
            is ForgotPasswordUiEvent.OnCodeChanged ->
                _uiState.update {
                    it.copy(code = event.value.filter(Char::isDigit).take(RESET_CODE_LENGTH), codeError = null, formError = null)
                }
            is ForgotPasswordUiEvent.OnNewPasswordChanged ->
                _uiState.update { it.copy(newPassword = event.value, newPasswordError = null, formError = null) }
            is ForgotPasswordUiEvent.OnConfirmChanged ->
                _uiState.update { it.copy(confirmPassword = event.value, confirmError = null) }
            ForgotPasswordUiEvent.OnTogglePasswordVisibility ->
                _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            ForgotPasswordUiEvent.OnSubmitClick -> when (_uiState.value.step) {
                ForgotStep.EMAIL -> sendCode(moveToCodeStep = true)
                ForgotStep.CODE -> submitReset()
            }
            ForgotPasswordUiEvent.OnResendClick -> if (_uiState.value.canResend) sendCode(moveToCodeStep = false)
            ForgotPasswordUiEvent.OnChangeEmailClick -> {
                cooldownJob?.cancel()
                _uiState.update {
                    ForgotPasswordUiState(email = it.email)
                }
            }
            ForgotPasswordUiEvent.OnBackClick ->
                viewModelScope.launch { _uiEffect.send(ForgotPasswordUiEffect.NavigateBack) }
        }
    }

    private fun sendCode(moveToCodeStep: Boolean) {
        val state = _uiState.value
        if (state.isLoading) return
        val email = state.email.trim()
        val emailError = when {
            email.isEmpty() -> context.getString(R.string.m1_login_error_email_required)
            !Validators.isValidEmail(email) -> context.getString(R.string.m1_login_error_email_invalid)
            else -> null
        }
        if (emailError != null) {
            _uiState.update { it.copy(emailError = emailError) }
            return
        }
        _uiState.update { it.copy(isLoading = true, formError = null) }
        viewModelScope.launch {
            when (val result = requestPasswordReset(email)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(isLoading = false, step = ForgotStep.CODE, code = "", codeError = null)
                    }
                    startCooldown()
                    if (!moveToCodeStep) {
                        _uiEffect.send(ForgotPasswordUiEffect.ShowMessage(context.getString(R.string.forgot_code_resent)))
                    }
                }
                is AppResult.Failure -> _uiState.update {
                    if (it.step == ForgotStep.EMAIL) it.copy(isLoading = false, emailError = result.error.message)
                    else it.copy(isLoading = false, formError = result.error.message)
                }
                is AppResult.Loading -> Unit
            }
        }
    }

    private fun submitReset() {
        val state = _uiState.value
        if (state.isLoading) return
        val codeError = if (state.code.length != RESET_CODE_LENGTH) context.getString(R.string.forgot_error_code_required) else null
        val passwordError = if (!Validators.isStrongPassword(state.newPassword)) context.getString(R.string.m1_password_rule_hint) else null
        val confirmError = if (state.confirmPassword != state.newPassword) context.getString(R.string.m1_cp_error_mismatch) else null
        if (codeError != null || passwordError != null || confirmError != null) {
            _uiState.update { it.copy(codeError = codeError, newPasswordError = passwordError, confirmError = confirmError) }
            return
        }
        _uiState.update { it.copy(isLoading = true, formError = null) }
        viewModelScope.launch {
            when (val result = resetPassword(state.email.trim(), state.code, state.newPassword)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    _uiEffect.send(ForgotPasswordUiEffect.ResetDone(context.getString(R.string.forgot_reset_done)))
                }
                is AppResult.Failure -> {
                    val code = (result.error as? com.pos.tax.reconciliation.core.result.AppError.Api)?.code
                    _uiState.update {
                        when (code) {
                            RESET_CODE_INVALID -> it.copy(isLoading = false, codeError = result.error.message)
                            PASSWORD_WEAK -> it.copy(isLoading = false, newPasswordError = result.error.message)
                            else -> it.copy(isLoading = false, formError = result.error.message)
                        }
                    }
                }
                is AppResult.Loading -> Unit
            }
        }
    }

    private fun startCooldown() {
        cooldownJob?.cancel()
        _uiState.update { it.copy(resendSeconds = RESEND_COOLDOWN_SECONDS) }
        cooldownJob = viewModelScope.launch {
            while (_uiState.value.resendSeconds > 0) {
                delay(1000)
                _uiState.update { it.copy(resendSeconds = (it.resendSeconds - 1).coerceAtLeast(0)) }
            }
        }
    }
}

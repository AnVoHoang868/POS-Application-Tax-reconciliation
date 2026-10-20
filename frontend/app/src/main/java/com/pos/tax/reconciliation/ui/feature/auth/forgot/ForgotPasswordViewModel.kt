package com.pos.tax.reconciliation.ui.feature.auth.forgot

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.validation.Validators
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

/**
 * Màn quên mật khẩu dành cho chủ cửa hàng.
 *
 * Mới có giao diện và kiểm tra email; việc gửi mã xác nhận qua email sẽ nối API sau cùng
 * (kế hoạch: làm cùng bước xác nhận qua email). Hiện bấm gửi chỉ báo "đang phát triển".
 */
@HiltViewModel
class ForgotPasswordViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(ForgotPasswordUiState())
    val uiState: StateFlow<ForgotPasswordUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ForgotPasswordUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: ForgotPasswordUiEvent) {
        when (event) {
            is ForgotPasswordUiEvent.OnEmailChanged ->
                _uiState.update { it.copy(email = event.value, emailError = null) }
            ForgotPasswordUiEvent.OnSubmitClick -> submit()
            ForgotPasswordUiEvent.OnBackClick ->
                viewModelScope.launch { _uiEffect.send(ForgotPasswordUiEffect.NavigateBack) }
        }
    }

    private fun submit() {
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
        // TODO(M1 - quên mật khẩu): gọi API gửi mã xác nhận qua email khi backend sẵn sàng.
        viewModelScope.launch {
            _uiEffect.send(ForgotPasswordUiEffect.ShowMessage(context.getString(R.string.forgot_coming_soon)))
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.auth.forgot

/** Hai bước: nhập email để nhận mã, rồi nhập mã 6 số cùng mật khẩu mới. */
enum class ForgotStep { EMAIL, CODE }

/** Mã xác nhận gồm đúng chừng này chữ số. */
const val RESET_CODE_LENGTH = 6

/** Chờ chừng này giây giữa hai lần xin mã (khớp RESET_RESEND_SECONDS của máy chủ). */
const val RESEND_COOLDOWN_SECONDS = 60

data class ForgotPasswordUiState(
    val step: ForgotStep = ForgotStep.EMAIL,
    val email: String = "",
    val emailError: String? = null,
    val code: String = "",
    val codeError: String? = null,
    val newPassword: String = "",
    val newPasswordError: String? = null,
    val confirmPassword: String = "",
    val confirmError: String? = null,
    val isPasswordVisible: Boolean = false,
    val formError: String? = null,
    val resendSeconds: Int = 0,
    val isLoading: Boolean = false
) {
    val canResend: Boolean get() = resendSeconds <= 0 && !isLoading
}

sealed interface ForgotPasswordUiEvent {
    data class OnEmailChanged(val value: String) : ForgotPasswordUiEvent
    data class OnCodeChanged(val value: String) : ForgotPasswordUiEvent
    data class OnNewPasswordChanged(val value: String) : ForgotPasswordUiEvent
    data class OnConfirmChanged(val value: String) : ForgotPasswordUiEvent
    data object OnTogglePasswordVisibility : ForgotPasswordUiEvent
    data object OnSubmitClick : ForgotPasswordUiEvent
    data object OnResendClick : ForgotPasswordUiEvent
    data object OnChangeEmailClick : ForgotPasswordUiEvent
    data object OnBackClick : ForgotPasswordUiEvent
}

sealed interface ForgotPasswordUiEffect {
    data class ShowMessage(val message: String) : ForgotPasswordUiEffect
    /** Đặt lại xong: quay về đăng nhập kèm thông báo. */
    data class ResetDone(val message: String) : ForgotPasswordUiEffect
    data object NavigateBack : ForgotPasswordUiEffect
}

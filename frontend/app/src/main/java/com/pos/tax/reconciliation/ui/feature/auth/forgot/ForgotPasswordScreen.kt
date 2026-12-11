package com.pos.tax.reconciliation.ui.feature.auth.forgot

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthHeroCompact
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthSheet

@Composable
fun ForgotPasswordScreen(
    viewModel: ForgotPasswordViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ForgotPasswordUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(effect.message)
                }
                is ForgotPasswordUiEffect.ResetDone -> {
                    Toast.makeText(context, effect.message, Toast.LENGTH_LONG).show()
                    onNavigateBack()
                }
                ForgotPasswordUiEffect.NavigateBack -> onNavigateBack()
            }
        }
    }

    ForgotPasswordContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        snackbarHostState = snackbarHostState
    )
}

@Composable
private fun ForgotPasswordContent(
    uiState: ForgotPasswordUiState,
    onEvent: (ForgotPasswordUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        containerColor = MaterialTheme.colorScheme.surface
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AuthHeroCompact(
                title = stringResource(id = R.string.forgot_title),
                onBack = { onEvent(ForgotPasswordUiEvent.OnBackClick) },
                backDescription = stringResource(id = R.string.m1_back_to_login),
                showKey = true
            )

            // Chỉ tấm form trắng cuộn; đầu trang đứng yên.
            AuthSheet(modifier = Modifier.weight(1f)) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .entrance(delayMillis = 80)
                ) {
                    when (uiState.step) {
                        ForgotStep.EMAIL -> EmailStep(uiState, onEvent)
                        ForgotStep.CODE -> CodeStep(uiState, onEvent)
                    }

                    StaffNote()

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        TextButton(onClick = { onEvent(ForgotPasswordUiEvent.OnBackClick) }) {
                            Text(
                                text = stringResource(id = R.string.m1_back_to_login),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Ghi chú cho nhân viên: mật khẩu của nhân viên do chủ cửa hàng đặt lại. */
@Composable
private fun StaffNote() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = stringResource(id = R.string.forgot_staff_note),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun EmailStep(uiState: ForgotPasswordUiState, onEvent: (ForgotPasswordUiEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AppTextField(
            value = uiState.email,
            onValueChange = { onEvent(ForgotPasswordUiEvent.OnEmailChanged(it)) },
            label = stringResource(id = R.string.forgot_email_label),
            placeholder = stringResource(id = R.string.register_admin_email_placeholder),
            leadingIcon = Icons.Default.AlternateEmail,
            error = uiState.emailError,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Done,
            onImeAction = { onEvent(ForgotPasswordUiEvent.OnSubmitClick) },
            maxLength = 255,
            enabled = !uiState.isLoading
        )
        AppPrimaryButton(
            text = stringResource(id = R.string.forgot_btn_send),
            onClick = { onEvent(ForgotPasswordUiEvent.OnSubmitClick) },
            enabled = uiState.email.isNotBlank(),
            loading = uiState.isLoading
        )
    }
}

/** Bước 2: nhập mã 6 số trong email và mật khẩu mới; có gửi lại mã (chờ 60 giây) và đổi email. */
@Composable
private fun CodeStep(uiState: ForgotPasswordUiState, onEvent: (ForgotPasswordUiEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(id = R.string.forgot_code_info, uiState.email.trim()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppTextField(
            value = uiState.code,
            onValueChange = { onEvent(ForgotPasswordUiEvent.OnCodeChanged(it)) },
            label = stringResource(id = R.string.forgot_code_label),
            placeholder = stringResource(id = R.string.forgot_code_placeholder),
            leadingIcon = Icons.Default.Pin,
            error = uiState.codeError,
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Next,
            maxLength = RESET_CODE_LENGTH,
            enabled = !uiState.isLoading
        )
        AppTextField(
            value = uiState.newPassword,
            onValueChange = { onEvent(ForgotPasswordUiEvent.OnNewPasswordChanged(it)) },
            label = stringResource(id = R.string.forgot_new_password_label),
            placeholder = stringResource(id = R.string.m1_password_mask),
            helper = stringResource(id = R.string.m1_password_rule_hint),
            leadingIcon = Icons.Default.Lock,
            error = uiState.newPasswordError,
            isPassword = true,
            passwordVisible = uiState.isPasswordVisible,
            onTogglePasswordVisibility = { onEvent(ForgotPasswordUiEvent.OnTogglePasswordVisibility) },
            togglePasswordDescription = stringResource(id = R.string.m1_toggle_password),
            imeAction = ImeAction.Next,
            maxLength = 128,
            enabled = !uiState.isLoading
        )
        AppTextField(
            value = uiState.confirmPassword,
            onValueChange = { onEvent(ForgotPasswordUiEvent.OnConfirmChanged(it)) },
            label = stringResource(id = R.string.forgot_confirm_label),
            placeholder = stringResource(id = R.string.m1_password_mask),
            leadingIcon = Icons.Default.Lock,
            error = uiState.confirmError,
            isPassword = true,
            passwordVisible = uiState.isPasswordVisible,
            onTogglePasswordVisibility = { onEvent(ForgotPasswordUiEvent.OnTogglePasswordVisibility) },
            togglePasswordDescription = stringResource(id = R.string.m1_toggle_password),
            imeAction = ImeAction.Done,
            onImeAction = { onEvent(ForgotPasswordUiEvent.OnSubmitClick) },
            maxLength = 128,
            enabled = !uiState.isLoading
        )
        uiState.formError?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        AppPrimaryButton(
            text = stringResource(id = R.string.forgot_btn_reset),
            onClick = { onEvent(ForgotPasswordUiEvent.OnSubmitClick) },
            enabled = uiState.code.length == RESET_CODE_LENGTH && uiState.newPassword.isNotBlank() && uiState.confirmPassword.isNotBlank(),
            loading = uiState.isLoading
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { onEvent(ForgotPasswordUiEvent.OnResendClick) }, enabled = uiState.canResend) {
                Text(
                    text = if (uiState.resendSeconds > 0) stringResource(id = R.string.forgot_resend_in, uiState.resendSeconds)
                    else stringResource(id = R.string.forgot_resend)
                )
            }
            TextButton(onClick = { onEvent(ForgotPasswordUiEvent.OnChangeEmailClick) }, enabled = !uiState.isLoading) {
                Text(text = stringResource(id = R.string.forgot_change_email))
            }
        }
    }
}

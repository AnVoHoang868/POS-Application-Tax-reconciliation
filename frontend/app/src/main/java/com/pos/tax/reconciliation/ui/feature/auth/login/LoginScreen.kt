package com.pos.tax.reconciliation.ui.feature.auth.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthFormError
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthHeroLarge
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthSheet

@Composable
fun LoginScreen(
    viewModel: LoginViewModel = hiltViewModel(),
    onLoginSuccess: (mustChangePassword: Boolean) -> Unit,
    onNavigateToRegisterStore: () -> Unit,
    onNavigateToForgotPassword: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is LoginUiEffect.Success -> onLoginSuccess(effect.userSession.user.mustChangePassword)
                LoginUiEffect.NavigateToRegisterStore -> onNavigateToRegisterStore()
            }
        }
    }

    LoginContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateToForgotPassword = onNavigateToForgotPassword
    )
}

@Composable
private fun LoginContent(
    uiState: LoginUiState,
    onEvent: (LoginUiEvent) -> Unit,
    onNavigateToForgotPassword: () -> Unit
) {
    // Nút đăng nhập chỉ bật khi đã nhập đủ hai ô (UIRule phần 3.2); kiểm tra định dạng vẫn do ViewModel xử lý.
    val canSubmit = uiState.email.isNotBlank() && uiState.password.isNotEmpty()

    AppScreenScaffold(containerColor = MaterialTheme.colorScheme.surface) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AuthHeroLarge(title = stringResource(id = R.string.auth_welcome_title))

            // Chỉ tấm form trắng cuộn; đầu trang đứng yên.
            AuthSheet(modifier = Modifier.weight(1f)) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .entrance(delayMillis = 80)
                ) {
                    uiState.formError?.let { message -> AuthFormError(message = message) }

                    AppTextField(
                        value = uiState.email,
                        onValueChange = { onEvent(LoginUiEvent.OnEmailChanged(it)) },
                        label = stringResource(id = R.string.auth_username_label),
                        placeholder = stringResource(id = R.string.m1_login_email_placeholder),
                        leadingIcon = Icons.Default.AlternateEmail,
                        error = uiState.emailError,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                        maxLength = 255,
                        enabled = !uiState.isLoading
                    )

                    // Ô mật khẩu, link quên mật khẩu và nút đăng nhập đi liền nhau (không cách 16dp như các ô khác).
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AppTextField(
                            value = uiState.password,
                            onValueChange = { onEvent(LoginUiEvent.OnPasswordChanged(it)) },
                            label = stringResource(id = R.string.auth_password_label),
                            placeholder = stringResource(id = R.string.m1_password_mask),
                            leadingIcon = Icons.Default.Lock,
                            error = uiState.passwordError,
                            isPassword = true,
                            passwordVisible = uiState.isPasswordVisible,
                            onTogglePasswordVisibility = { onEvent(LoginUiEvent.OnTogglePasswordVisibility) },
                            togglePasswordDescription = stringResource(id = R.string.m1_toggle_password),
                            imeAction = ImeAction.Done,
                            onImeAction = { onEvent(LoginUiEvent.OnLoginClick) },
                            maxLength = 128,
                            enabled = !uiState.isLoading
                        )

                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(
                                        enabled = !uiState.isLoading,
                                        role = Role.Button,
                                        onClick = onNavigateToForgotPassword
                                    )
                                    .padding(horizontal = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(id = R.string.auth_forgot_link),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        AppPrimaryButton(
                            text = stringResource(id = R.string.auth_btn_login),
                            onClick = { onEvent(LoginUiEvent.OnLoginClick) },
                            enabled = canSubmit,
                            loading = uiState.isLoading,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        DividerLine(modifier = Modifier.weight(1f))
                        Text(
                            text = stringResource(id = R.string.auth_no_store_divider),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DividerLine(modifier = Modifier.weight(1f))
                    }

                    AppOutlinedButton(
                        text = stringResource(id = R.string.auth_register_link),
                        onClick = { onEvent(LoginUiEvent.OnNavigateToRegisterStore) },
                        enabled = !uiState.isLoading,
                        leadingIcon = Icons.Default.Storefront
                    )
                }
            }
        }
    }
}

@Composable
private fun DividerLine(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

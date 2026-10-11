package com.pos.tax.reconciliation.ui.feature.auth.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthBrandHeader
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthFormError

@Composable
fun LoginScreen(
    viewModel: LoginViewModel = hiltViewModel(),
    onLoginSuccess: (mustChangePassword: Boolean) -> Unit,
    onNavigateToRegisterStore: () -> Unit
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

    LoginContent(uiState = uiState, onEvent = viewModel::onEvent)
}

@Composable
private fun LoginContent(
    uiState: LoginUiState,
    onEvent: (LoginUiEvent) -> Unit
) {
    AppScreenScaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AuthBrandHeader(
                title = stringResource(id = R.string.auth_welcome_title),
                subtitle = stringResource(id = R.string.auth_welcome_subtitle),
                modifier = Modifier.entrance()
            )

            Spacer(Modifier.height(32.dp))

            Column(modifier = Modifier.fillMaxWidth().entrance(delayMillis = 80)) {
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

                Spacer(Modifier.height(12.dp))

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

                uiState.formError?.let { message ->
                    Spacer(Modifier.height(4.dp))
                    AuthFormError(message = message)
                }

                Spacer(Modifier.height(20.dp))

                AppPrimaryButton(
                    text = stringResource(id = R.string.auth_btn_login),
                    onClick = { onEvent(LoginUiEvent.OnLoginClick) },
                    loading = uiState.isLoading
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(id = R.string.auth_dont_have_account),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = { onEvent(LoginUiEvent.OnNavigateToRegisterStore) },
                        enabled = !uiState.isLoading
                    ) {
                        Text(
                            text = stringResource(id = R.string.auth_register_link),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

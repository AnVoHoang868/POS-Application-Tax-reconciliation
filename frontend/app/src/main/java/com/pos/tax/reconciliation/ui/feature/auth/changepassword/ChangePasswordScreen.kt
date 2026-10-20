package com.pos.tax.reconciliation.ui.feature.auth.changepassword

import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.products.form.components.FormNote
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Key
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField

/**
 * Màn đổi mật khẩu. [forced] = true khi tài khoản có cờ mustChangePassword: không có nút quay lại
 * và chặn nút Back hệ thống cho tới khi đổi xong (M1-R6).
 */
@Composable
fun ChangePasswordScreen(
    forced: Boolean,
    viewModel: ChangePasswordViewModel = hiltViewModel(),
    onDone: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler(enabled = forced) { /* bắt buộc đổi mật khẩu */ }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                ChangePasswordUiEffect.Success -> onDone()
                is ChangePasswordUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }

    ChangePasswordContent(
        forced = forced,
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    )
}

@Composable
private fun ChangePasswordContent(
    forced: Boolean,
    uiState: ChangePasswordUiState,
    onEvent: (ChangePasswordUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val toggleDescription = stringResource(id = R.string.m1_toggle_password)
    val toggle = { onEvent(ChangePasswordUiEvent.OnToggleVisibility) }

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(id = if (forced) R.string.m1_cp_forced_title else R.string.m1_cp_title),
                    // Bắt buộc đổi mật khẩu: không có nút quay lại.
                    onBack = if (forced) null else onNavigateBack
                )
            }
        },
        bottomBar = {
            AppBottomActionBar {
                AppPrimaryButton(
                    text = stringResource(id = R.string.m1_cp_submit),
                    onClick = { onEvent(ChangePasswordUiEvent.OnSubmit) },
                    loading = uiState.isLoading
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (forced) {
                FormNote(
                    text = stringResource(id = R.string.m1_cp_forced_desc),
                    icon = Icons.Default.Shield,
                    warning = true
                )
            } else {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(
                            Icons.Default.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            AppSectionCard(
                title = stringResource(id = R.string.ui_cp_section),
                icon = Icons.Default.Lock
            ) {
                AppTextField(
                    value = uiState.currentPassword,
                    onValueChange = { onEvent(ChangePasswordUiEvent.OnCurrentChanged(it)) },
                    label = stringResource(id = R.string.m1_cp_current),
                    leadingIcon = Icons.Default.Lock,
                    error = uiState.currentError,
                    isPassword = true,
                    passwordVisible = uiState.isPasswordVisible,
                    onTogglePasswordVisibility = toggle,
                    togglePasswordDescription = toggleDescription,
                    maxLength = 128,
                    enabled = !uiState.isLoading
                )
                AppTextField(
                    value = uiState.newPassword,
                    onValueChange = { onEvent(ChangePasswordUiEvent.OnNewChanged(it)) },
                    label = stringResource(id = R.string.m1_cp_new),
                    leadingIcon = Icons.Default.Lock,
                    helper = stringResource(id = R.string.m1_password_rule_hint),
                    error = uiState.newError,
                    isPassword = true,
                    passwordVisible = uiState.isPasswordVisible,
                    onTogglePasswordVisibility = toggle,
                    togglePasswordDescription = toggleDescription,
                    maxLength = 128,
                    enabled = !uiState.isLoading
                )
                AppTextField(
                    value = uiState.confirmPassword,
                    onValueChange = { onEvent(ChangePasswordUiEvent.OnConfirmChanged(it)) },
                    label = stringResource(id = R.string.m1_cp_confirm),
                    leadingIcon = Icons.Default.Lock,
                    error = uiState.confirmError,
                    isPassword = true,
                    passwordVisible = uiState.isPasswordVisible,
                    onTogglePasswordVisibility = toggle,
                    togglePasswordDescription = toggleDescription,
                    imeAction = ImeAction.Done,
                    onImeAction = { onEvent(ChangePasswordUiEvent.OnSubmit) },
                    maxLength = 128,
                    enabled = !uiState.isLoading
                )
            }
        }
    }
}

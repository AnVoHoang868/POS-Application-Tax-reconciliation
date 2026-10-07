package com.pos.tax.reconciliation.ui.feature.auth.register

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.common.popIn
import androidx.compose.foundation.layout.Box

@Composable
fun RegisterStoreScreen(
    viewModel: RegisterStoreViewModel = hiltViewModel(),
    onNavigateToLogin: () -> Unit,
    onRegistered: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                RegisterStoreUiEffect.Success -> onRegistered()
                is RegisterStoreUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                RegisterStoreUiEffect.NavigateToLogin -> onNavigateToLogin()
            }
        }
    }

    RegisterStoreContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegisterStoreContent(
    uiState: RegisterStoreUiState,
    onEvent: (RegisterStoreUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.auth_register_store_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { onEvent(RegisterStoreUiEvent.OnNavigateToLogin) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.m1_back_to_login)
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionCard(
                icon = { Icon(Icons.Default.Storefront, null, tint = MaterialTheme.colorScheme.primary) },
                title = stringResource(id = R.string.register_section_store_title),
                modifier = Modifier.entrance()
            ) {
                AppTextField(
                    value = uiState.storeName,
                    onValueChange = { onEvent(RegisterStoreUiEvent.OnStoreNameChanged(it)) },
                    label = stringResource(id = R.string.auth_store_name_label),
                    leadingIcon = Icons.Default.Storefront,
                    error = uiState.storeNameError,
                    capitalization = KeyboardCapitalization.Words,
                    maxLength = 255,
                    enabled = !uiState.isLoading
                )
                AppTextField(
                    value = uiState.taxCode,
                    onValueChange = { onEvent(RegisterStoreUiEvent.OnTaxCodeChanged(it.filter(Char::isDigit))) },
                    label = stringResource(id = R.string.auth_tax_code_label),
                    helper = stringResource(id = R.string.m1_field_optional),
                    leadingIcon = Icons.AutoMirrored.Filled.ReceiptLong,
                    keyboardType = KeyboardType.Number,
                    maxLength = 14,
                    enabled = !uiState.isLoading
                )
                AppTextField(
                    value = uiState.phone,
                    onValueChange = { onEvent(RegisterStoreUiEvent.OnPhoneChanged(it)) },
                    label = stringResource(id = R.string.auth_phone_label),
                    helper = stringResource(id = R.string.m1_field_optional),
                    error = uiState.phoneError,
                    leadingIcon = Icons.Default.Phone,
                    keyboardType = KeyboardType.Phone,
                    maxLength = 15,
                    enabled = !uiState.isLoading
                )
            }

            SectionCard(
                icon = { Icon(Icons.Default.Person, null, tint = MaterialTheme.colorScheme.primary) },
                title = stringResource(id = R.string.register_section_admin_title),
                modifier = Modifier.entrance(delayMillis = 80)
            ) {
                AppTextField(
                    value = uiState.adminName,
                    onValueChange = { onEvent(RegisterStoreUiEvent.OnAdminNameChanged(it)) },
                    label = stringResource(id = R.string.auth_admin_name_label),
                    helper = stringResource(id = R.string.m1_field_optional),
                    leadingIcon = Icons.Default.Person,
                    capitalization = KeyboardCapitalization.Words,
                    maxLength = 255,
                    enabled = !uiState.isLoading
                )
                AppTextField(
                    value = uiState.adminEmail,
                    onValueChange = { onEvent(RegisterStoreUiEvent.OnAdminEmailChanged(it)) },
                    label = stringResource(id = R.string.auth_admin_email_label),
                    leadingIcon = Icons.Default.AlternateEmail,
                    error = uiState.adminEmailError,
                    keyboardType = KeyboardType.Email,
                    maxLength = 255,
                    enabled = !uiState.isLoading
                )
                AppTextField(
                    value = uiState.password,
                    onValueChange = { onEvent(RegisterStoreUiEvent.OnPasswordChanged(it)) },
                    label = stringResource(id = R.string.auth_new_password_label),
                    helper = stringResource(id = R.string.m1_password_rule_hint),
                    leadingIcon = Icons.Default.Lock,
                    error = uiState.passwordError,
                    isPassword = true,
                    passwordVisible = uiState.isPasswordVisible,
                    onTogglePasswordVisibility = { onEvent(RegisterStoreUiEvent.OnTogglePasswordVisibility) },
                    togglePasswordDescription = stringResource(id = R.string.m1_toggle_password),
                    imeAction = ImeAction.Done,
                    onImeAction = { onEvent(RegisterStoreUiEvent.OnSubmitClick) },
                    maxLength = 128,
                    enabled = !uiState.isLoading
                )
            }

            AppPrimaryButton(
                text = stringResource(id = R.string.register_btn_submit),
                onClick = { onEvent(RegisterStoreUiEvent.OnSubmitClick) },
                loading = uiState.isLoading,
                modifier = Modifier.entrance(delayMillis = 140)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(id = R.string.register_have_account),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = { onEvent(RegisterStoreUiEvent.OnNavigateToLogin) },
                    enabled = !uiState.isLoading
                ) {
                    Text(
                        text = stringResource(id = R.string.register_btn_login_link),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SectionCard(
    icon: @Composable () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.popIn(delayMillis = 200)) { icon() }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

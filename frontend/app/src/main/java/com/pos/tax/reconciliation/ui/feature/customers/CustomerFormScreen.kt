package com.pos.tax.reconciliation.ui.feature.customers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.asText
import kotlinx.coroutines.launch

/** Form thêm/sửa khách hàng: màn riêng, mở từ danh sách hoặc chi tiết. */
@Composable
fun CustomerFormScreen(
    viewModel: CustomerFormViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is CustomerFormUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                is CustomerFormUiEffect.Saved -> onNavigateBack()
            }
        }
    }

    CustomerFormContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerFormContent(
    uiState: CustomerFormUiState,
    onEvent: (CustomerFormUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val title = if (uiState.isEdit) R.string.m4_customer_form_edit_title else R.string.m4_customer_form_add_title
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m1_back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            if (!uiState.isLoading && uiState.loadError == null && uiState.canWrite) {
                AppBottomActionBar {
                    AppPrimaryButton(
                        text = stringResource(R.string.m4_customer_btn_save),
                        onClick = { onEvent(CustomerFormUiEvent.OnSubmit) },
                        enabled = uiState.canSubmit,
                        loading = uiState.isSaving
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading -> LoadingState()
                uiState.loadError != null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(CustomerFormUiEvent.OnRetryLoad) }
                )
                !uiState.canWrite -> ErrorState(
                    message = stringResource(R.string.m4_customer_no_permission),
                    retryLabel = stringResource(R.string.m1_back),
                    onRetry = onNavigateBack
                )
                else -> FormBody(uiState, onEvent)
            }
        }
    }
}

@Composable
private fun FormBody(uiState: CustomerFormUiState, onEvent: (CustomerFormUiEvent) -> Unit) {
    val busy = uiState.isSaving
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Ảnh đại diện xem trước: đổi theo tên đang nhập.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).entrance()
        ) {
            if (uiState.name.isBlank()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(84.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape)
                ) {
                    Icon(Icons.Default.Person, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                }
            } else {
                AppAvatar(name = uiState.name, size = 84.dp, muted = !uiState.isActive)
            }
        }

        AppSectionCard(
            title = stringResource(R.string.m4_customer_section_main),
            icon = Icons.Default.Person,
            modifier = Modifier.entrance(delayMillis = 40)
        ) {
            AppTextField(
                value = uiState.name,
                onValueChange = { onEvent(CustomerFormUiEvent.OnNameChanged(it)) },
                label = stringResource(R.string.m4_customer_field_name),
                leadingIcon = Icons.Default.Person,
                error = uiState.nameError.asText(),
                maxLength = NAME_MAX_LENGTH,
                capitalization = KeyboardCapitalization.Words,
                enabled = !busy
            )
            AppTextField(
                value = uiState.phone,
                onValueChange = { onEvent(CustomerFormUiEvent.OnPhoneChanged(it)) },
                label = stringResource(R.string.m4_customer_field_phone),
                leadingIcon = Icons.Default.Phone,
                helper = stringResource(R.string.m1_field_optional),
                error = uiState.phoneError.asText(),
                keyboardType = KeyboardType.Phone,
                maxLength = PHONE_MAX_LENGTH,
                enabled = !busy
            )
        }

        AppSectionCard(
            title = stringResource(R.string.m4_customer_section_more),
            icon = Icons.Default.Email,
            modifier = Modifier.entrance(delayMillis = 80)
        ) {
            AppTextField(
                value = uiState.email,
                onValueChange = { onEvent(CustomerFormUiEvent.OnEmailChanged(it)) },
                label = stringResource(R.string.m4_customer_field_email),
                leadingIcon = Icons.Default.Email,
                helper = stringResource(R.string.m1_field_optional),
                error = uiState.emailError.asText(),
                keyboardType = KeyboardType.Email,
                maxLength = EMAIL_MAX_LENGTH,
                enabled = !busy
            )
            AppTextField(
                value = uiState.address,
                onValueChange = { onEvent(CustomerFormUiEvent.OnAddressChanged(it)) },
                label = stringResource(R.string.m4_customer_field_address),
                leadingIcon = Icons.Default.Home,
                helper = stringResource(R.string.m1_field_optional),
                maxLength = ADDRESS_MAX_LENGTH,
                capitalization = KeyboardCapitalization.Sentences,
                enabled = !busy
            )
        }

        AppSectionCard(
            title = stringResource(R.string.m4_customer_section_note),
            icon = Icons.Default.Description,
            modifier = Modifier.entrance(delayMillis = 120)
        ) {
            AppTextField(
                value = uiState.note,
                onValueChange = { onEvent(CustomerFormUiEvent.OnNoteChanged(it)) },
                label = stringResource(R.string.m4_customer_field_note),
                helper = stringResource(R.string.m1_field_optional),
                maxLength = NOTE_MAX_LENGTH,
                singleLine = false,
                imeAction = ImeAction.Default,
                capitalization = KeyboardCapitalization.Sentences,
                enabled = !busy
            )
        }

        if (uiState.isEdit) {
            AppSectionCard(
                title = stringResource(R.string.m4_customer_section_status),
                icon = Icons.Default.ToggleOn,
                modifier = Modifier.entrance(delayMillis = 160)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.m4_customer_field_active), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.m4_customer_field_active_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.isActive,
                        onCheckedChange = { onEvent(CustomerFormUiEvent.OnActiveChanged(it)) },
                        enabled = !busy
                    )
                }
            }
        }
    }
}

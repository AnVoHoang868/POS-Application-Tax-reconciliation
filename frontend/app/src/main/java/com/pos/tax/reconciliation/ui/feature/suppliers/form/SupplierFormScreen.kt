package com.pos.tax.reconciliation.ui.feature.suppliers.form

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.asText
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.suppliers.SUPPLIER_ADDRESS_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.suppliers.SUPPLIER_EMAIL_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.suppliers.SUPPLIER_NAME_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.suppliers.SUPPLIER_NOTE_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.suppliers.SUPPLIER_PHONE_MAX_LENGTH
import kotlinx.coroutines.launch

/** Form thêm/sửa nhà cung cấp: màn riêng, mở từ danh sách hoặc chi tiết. */
@Composable
fun SupplierFormScreen(
    viewModel: SupplierFormViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onSaved: (String) -> Unit = { onNavigateBack() }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is SupplierFormUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                is SupplierFormUiEffect.Saved -> onSaved(effect.supplierId)
            }
        }
    }

    SupplierFormContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

@Composable
private fun SupplierFormContent(
    uiState: SupplierFormUiState,
    onEvent: (SupplierFormUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val title = if (uiState.isEdit) R.string.m3_supplier_form_edit_title else R.string.m3_supplier_form_add_title
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(title),
                    onBack = onNavigateBack
                )
            }
        },
        bottomBar = {
            if (!uiState.isLoading && uiState.loadError == null && uiState.canWrite) {
                AppBottomActionBar {
                    AppPrimaryButton(
                        text = stringResource(R.string.m3_supplier_btn_save),
                        onClick = { onEvent(SupplierFormUiEvent.OnSubmit) },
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
                    onRetry = { onEvent(SupplierFormUiEvent.OnRetryLoad) }
                )
                !uiState.canWrite -> ErrorState(
                    message = stringResource(R.string.m3_supplier_no_permission),
                    retryLabel = stringResource(R.string.m1_back),
                    onRetry = onNavigateBack
                )
                else -> FormBody(uiState, onEvent)
            }
        }
    }
}

@Composable
private fun FormBody(uiState: SupplierFormUiState, onEvent: (SupplierFormUiEvent) -> Unit) {
    val busy = uiState.isSaving
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
                    Icon(Icons.Default.LocalShipping, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                }
            } else {
                AppAvatar(name = uiState.name, size = 84.dp, muted = !uiState.isActive)
            }
        }

        AppSectionCard(
            title = stringResource(R.string.m3_supplier_section_main),
            icon = Icons.Default.LocalShipping,
            modifier = Modifier.entrance(delayMillis = 40)
        ) {
            AppTextField(
                value = uiState.name,
                onValueChange = { onEvent(SupplierFormUiEvent.OnNameChanged(it)) },
                label = stringResource(R.string.m3_supplier_field_name),
                leadingIcon = Icons.Default.LocalShipping,
                error = uiState.nameError.asText(),
                maxLength = SUPPLIER_NAME_MAX_LENGTH,
                capitalization = KeyboardCapitalization.Words,
                enabled = !busy
            )
            AppTextField(
                value = uiState.phone,
                onValueChange = { onEvent(SupplierFormUiEvent.OnPhoneChanged(it)) },
                label = stringResource(R.string.m3_supplier_field_phone),
                leadingIcon = Icons.Default.Phone,
                helper = stringResource(R.string.m1_field_optional),
                error = uiState.phoneError.asText(),
                keyboardType = KeyboardType.Phone,
                maxLength = SUPPLIER_PHONE_MAX_LENGTH,
                enabled = !busy
            )
        }

        AppSectionCard(
            title = stringResource(R.string.m3_supplier_section_more),
            icon = Icons.Default.Email,
            modifier = Modifier.entrance(delayMillis = 80)
        ) {
            AppTextField(
                value = uiState.email,
                onValueChange = { onEvent(SupplierFormUiEvent.OnEmailChanged(it)) },
                label = stringResource(R.string.m3_supplier_field_email),
                leadingIcon = Icons.Default.Email,
                helper = stringResource(R.string.m1_field_optional),
                error = uiState.emailError.asText(),
                keyboardType = KeyboardType.Email,
                maxLength = SUPPLIER_EMAIL_MAX_LENGTH,
                enabled = !busy
            )
            AppTextField(
                value = uiState.address,
                onValueChange = { onEvent(SupplierFormUiEvent.OnAddressChanged(it)) },
                label = stringResource(R.string.m3_supplier_field_address),
                leadingIcon = Icons.Default.Home,
                helper = stringResource(R.string.m1_field_optional),
                maxLength = SUPPLIER_ADDRESS_MAX_LENGTH,
                capitalization = KeyboardCapitalization.Sentences,
                enabled = !busy
            )
        }

        AppSectionCard(
            title = stringResource(R.string.m3_supplier_section_note),
            icon = Icons.Default.Description,
            modifier = Modifier.entrance(delayMillis = 120)
        ) {
            AppTextField(
                value = uiState.note,
                onValueChange = { onEvent(SupplierFormUiEvent.OnNoteChanged(it)) },
                label = stringResource(R.string.m3_supplier_field_note),
                helper = stringResource(R.string.m1_field_optional),
                maxLength = SUPPLIER_NOTE_MAX_LENGTH,
                singleLine = false,
                imeAction = ImeAction.Default,
                capitalization = KeyboardCapitalization.Sentences,
                enabled = !busy
            )
        }

        if (uiState.isEdit) {
            AppSectionCard(
                title = stringResource(R.string.m3_supplier_section_status),
                icon = Icons.Default.ToggleOn,
                modifier = Modifier.entrance(delayMillis = 160)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.m3_supplier_field_active), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.m3_supplier_field_active_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.isActive,
                        onCheckedChange = { onEvent(SupplierFormUiEvent.OnActiveChanged(it)) },
                        enabled = !busy
                    )
                }
            }
        }
    }
}

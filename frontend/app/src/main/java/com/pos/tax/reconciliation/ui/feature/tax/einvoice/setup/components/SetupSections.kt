package com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.einvoiceTime
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.messageRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.safeSetupUrl
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.CLIENT_ID_MAX
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.CLIENT_SECRET_MAX
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.TaxEinvoiceSetupUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.TaxEinvoiceSetupUiState
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.shortenMiddle
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.titleRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.tone
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Thẻ trạng thái kết nối SePay theo `setup_status`; khi tạm ngừng có thêm hướng dẫn theo `suspended_reason`.
 * Chỉ hiện `client_id_masked`, không có chỗ nào hiển thị khóa bí mật.
 */
@Composable
fun SetupStatusCard(uiState: TaxEinvoiceSetupUiState, onEvent: (TaxEinvoiceSetupUiEvent) -> Unit, modifier: Modifier = Modifier) {
    val setup = uiState.setup
    val status = uiState.status
    AppSectionCard(title = stringResource(R.string.m11_sepay_card_status), icon = Icons.Default.Link, modifier = modifier, tonal = true) {
        AppStatusChip(
            stringResource(status.titleRes()), status.tone(), icon = statusIcon(status), accessible = true,
            modifier = Modifier.testTag("sepay_status")
        )
        Text(stringResource(status.messageRes(uiState.registration?.providerCode)), style = MaterialTheme.typography.bodyMedium)
        if (status == SetupStatus.SUSPENDED) {
            TaxAlertCard(
                ChipTone.Error, Icons.Default.ErrorOutline, stringResource(setup?.suspendedReason.messageRes()),
                modifier = Modifier.testTag("sepay_suspended_reason")
            )
            setup?.suspendedAt?.let { Text(stringResource(R.string.m11_sepay_suspended_at, einvoiceTime(it)), style = MaterialTheme.typography.bodySmall) }
        }
        setup?.clientIdMasked?.let { InfoLine(stringResource(R.string.m11_sepay_client_id), it) }
        setup?.providerAccountId?.let { InfoLine(stringResource(R.string.m11_sepay_account), shortenMiddle(it)) }
        setup?.templateCode?.let { InfoLine(stringResource(R.string.m11_sepay_template), it) }
        setup?.invoiceSeries?.let { InfoLine(stringResource(R.string.m11_sepay_series), it) }
        uiState.quotaRemaining?.let { InfoLine(stringResource(R.string.m11_sepay_quota), it.toString()) }
        if (safeSetupUrl(setup?.setupUrl) != null && status != SetupStatus.READY) {
            TextButton(
                onClick = { onEvent(TaxEinvoiceSetupUiEvent.OnOpenSetupUrl) },
                modifier = Modifier.heightIn(min = PosSize.touch).testTag("sepay_open_url")
            ) { Text(stringResource(R.string.m11_sepay_open_url)) }
        }
        if (status == SetupStatus.WAITING_TAX_APPROVAL || status == SetupStatus.NEEDS_SELECTION) {
            AppOutlinedButton(
                text = stringResource(R.string.m11_sepay_refresh),
                onClick = { onEvent(TaxEinvoiceSetupUiEvent.OnRefresh) },
                enabled = uiState.isOnline && !uiState.isBusy,
                legibleDisabled = true,
                modifier = Modifier.testTag("sepay_refresh")
            )
        }
    }
}

private fun statusIcon(status: SetupStatus) = when (status) {
    SetupStatus.READY -> Icons.Default.CheckCircle
    SetupStatus.WAITING_TAX_APPROVAL, SetupStatus.NEEDS_SELECTION -> Icons.Default.Schedule
    SetupStatus.SUSPENDED, SetupStatus.REJECTED -> Icons.Default.ErrorOutline
    SetupStatus.NOT_CONNECTED, SetupStatus.UNKNOWN -> Icons.Default.Block
}

/**
 * Thẻ nhập khóa: `client_id` và `client_secret` (ô che ký tự, không gợi ý tự điền). Khóa bí mật bị xóa khỏi state khi
 * gửi nên sau lỗi ô này trống và phải gõ lại.
 */
@Composable
fun CredentialsCard(uiState: TaxEinvoiceSetupUiState, onEvent: (TaxEinvoiceSetupUiEvent) -> Unit, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_sepay_card_credentials), icon = Icons.Default.VpnKey, modifier = modifier, tonal = true) {
        Text(stringResource(R.string.m11_sepay_credentials_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val clipboard = LocalClipboardManager.current
        AppTextField(
            value = uiState.clientId,
            onValueChange = { onEvent(TaxEinvoiceSetupUiEvent.OnClientIdChanged(it)) },
            label = stringResource(R.string.m11_sepay_client_id),
            enabled = !uiState.isBusy,
            maxLength = CLIENT_ID_MAX,
            keyboardType = KeyboardType.Ascii,
            modifier = Modifier.testTag("sepay_client_id")
        )
        PasteButton(enabled = !uiState.isBusy, tag = "sepay_paste_id") {
            clipboard.getText()?.text?.let { onEvent(TaxEinvoiceSetupUiEvent.OnClientIdChanged(it.trim())) }
        }
        AppTextField(
            value = uiState.clientSecret,
            onValueChange = { onEvent(TaxEinvoiceSetupUiEvent.OnSecretChanged(it)) },
            label = stringResource(R.string.m11_sepay_client_secret),
            enabled = !uiState.isBusy,
            maxLength = CLIENT_SECRET_MAX,
            keyboardType = KeyboardType.Password,
            isPassword = true,
            passwordVisible = uiState.secretVisible,
            onTogglePasswordVisibility = { onEvent(TaxEinvoiceSetupUiEvent.OnToggleSecretVisible) },
            togglePasswordDescription = stringResource(R.string.m11_sepay_toggle_secret),
            modifier = Modifier.testTag("sepay_client_secret")
        )
        PasteButton(enabled = !uiState.isBusy, tag = "sepay_paste_secret") {
            clipboard.getText()?.text?.let { onEvent(TaxEinvoiceSetupUiEvent.OnSecretChanged(it.trim())) }
        }
        Text(stringResource(R.string.m11_sepay_secret_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        uiState.formError?.let {
            TaxAlertCard(ChipTone.Error, Icons.Default.WarningAmber, stringResource(it.messageRes()), modifier = Modifier.testTag("sepay_form_error"))
        }
        if (!uiState.isOnline) {
            Text(stringResource(R.string.m11_einv_why_offline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppPrimaryButton(
            text = stringResource(if (uiState.isSaving) R.string.m11_sepay_btn_saving else R.string.m11_sepay_btn_save),
            onClick = { onEvent(TaxEinvoiceSetupUiEvent.OnSaveCredentials) },
            enabled = uiState.canSave,
            loading = uiState.isSaving,
            legibleDisabled = true,
            modifier = Modifier.testTag("sepay_save")
        )
    }
}

/** Nút "Dán": chỉ đọc clipboard khi người dùng bấm, không tự đọc khi mở màn. */
@Composable
private fun PasteButton(enabled: Boolean, tag: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = PosSize.touch).testTag(tag)) {
        Text(stringResource(R.string.m11_guide_paste))
    }
}

/** Nút xóa khóa (chỉ khi đang có khóa đã lưu); hộp xác nhận do màn dựng. */
@Composable
fun DeleteCredentialsButton(uiState: TaxEinvoiceSetupUiState, onEvent: (TaxEinvoiceSetupUiEvent) -> Unit, modifier: Modifier = Modifier) {
    if (uiState.setup?.credentialsSaved != true || !uiState.canManage) return
    AppOutlinedButton(
        text = stringResource(if (uiState.isDeleting) R.string.m11_sepay_btn_deleting else R.string.m11_sepay_btn_delete),
        onClick = { onEvent(TaxEinvoiceSetupUiEvent.OnAskDelete) },
        enabled = uiState.canDelete,
        legibleDisabled = true,
        modifier = modifier.fillMaxWidth().testTag("sepay_delete")
    )
}

/** Thẻ chọn tài khoản, mẫu và ký hiệu khi `NEEDS_SELECTION`. Chỉ tài khoản đang hoạt động mới chọn được. */
@Composable
fun SelectionCard(uiState: TaxEinvoiceSetupUiState, onEvent: (TaxEinvoiceSetupUiEvent) -> Unit, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_sepay_card_selection), icon = Icons.Default.Link, modifier = modifier, tonal = true) {
        Text(stringResource(R.string.m11_sepay_selection_account), style = MaterialTheme.typography.labelLarge)
        uiState.accounts.forEach { account ->
            SheetOptionRow(
                text = shortenMiddle(account.id),
                selected = account.id == uiState.selectedAccountId,
                onClick = { onEvent(TaxEinvoiceSetupUiEvent.OnSelectAccount(account.id)) },
                supporting = account.provider.takeIf { it.isNotBlank() },
                enabled = account.active && !uiState.isBusy,
                modifier = Modifier.testTag("sepay_account")
            )
        }
        val templates = uiState.accounts.firstOrNull { it.id == uiState.selectedAccountId }?.templates.orEmpty()
        if (templates.isNotEmpty()) {
            Text(stringResource(R.string.m11_sepay_selection_template), style = MaterialTheme.typography.labelLarge)
            templates.forEach { template ->
                SheetOptionRow(
                    text = stringResource(R.string.m11_sepay_template_row, template.templateCode, template.invoiceSeries),
                    selected = template.key == uiState.selectedTemplateKey,
                    onClick = { onEvent(TaxEinvoiceSetupUiEvent.OnSelectTemplate(template.key)) },
                    supporting = template.invoiceLabel.takeIf { it.isNotBlank() },
                    enabled = !uiState.isBusy,
                    modifier = Modifier.testTag("sepay_template")
                )
            }
        }
        uiState.formError?.let {
            TaxAlertCard(ChipTone.Error, Icons.Default.WarningAmber, stringResource(it.messageRes()), modifier = Modifier.testTag("sepay_selection_error"))
        }
        AppPrimaryButton(
            text = stringResource(if (uiState.isSelecting) R.string.m11_sepay_btn_saving else R.string.m11_sepay_btn_confirm_selection),
            onClick = { onEvent(TaxEinvoiceSetupUiEvent.OnConfirmSelection) },
            enabled = uiState.canConfirmSelection,
            loading = uiState.isSelecting,
            legibleDisabled = true,
            modifier = Modifier.testTag("sepay_confirm_selection")
        )
    }
}

/** Một dòng nhãn trái, giá trị phải. */
@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(vertical = PosSpacing.xs)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

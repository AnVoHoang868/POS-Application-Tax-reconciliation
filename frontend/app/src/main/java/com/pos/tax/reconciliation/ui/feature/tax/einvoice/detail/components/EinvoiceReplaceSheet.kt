package com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomSheet
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.BUYER_COMPANY
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.BUYER_PERSONAL
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.TaxEinvoiceUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.TaxEinvoiceUiState
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.adjustMessageRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.messageRes
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Thẻ "Hóa đơn thay thế": giải thích khi nào dùng và nút mở bảng nhập người mua. Chỉ dựng với hóa đơn bán đã phát hành. */
@Composable
fun ReplaceCard(uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_einv_replace_card), icon = Icons.Default.SwapHoriz, modifier = modifier) {
        Text(
            stringResource(R.string.m11_einv_replace_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppOutlinedButton(
            text = stringResource(R.string.m11_einv_btn_replace),
            onClick = { onEvent(TaxEinvoiceUiEvent.OnReplaceOpen) },
            enabled = uiState.canOpenReplace,
            legibleDisabled = true,
            modifier = Modifier.testTag("einv_replace_open")
        )
    }
}

/** Bảng đáy nhập người mua. Bỏ trống cả bốn ô là giữ người mua của đơn bán. */
@Composable
fun ReplaceSheet(uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit) {
    AppBottomSheet(
        title = stringResource(R.string.m11_einv_replace_sheet_title),
        onDismiss = { onEvent(TaxEinvoiceUiEvent.OnReplaceDismiss) },
        footer = {
            AppPrimaryButton(
                text = stringResource(if (uiState.isReplacing) R.string.m11_einv_replace_busy else R.string.m11_einv_replace_confirm),
                onClick = { onEvent(TaxEinvoiceUiEvent.OnReplaceConfirm) },
                enabled = uiState.replaceEnabled,
                loading = uiState.isReplacing,
                legibleDisabled = true,
                modifier = Modifier.testTag("einv_replace_confirm")
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.testTag("einv_replace_sheet")) {
            BuyerFields(uiState, onEvent)
            uiState.replaceError?.let {
                Text(
                    stringResource(it.messageRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = PosSpacing.xs).testTag("einv_replace_error")
                )
            }
        }
    }
}

/** Các ô người mua dùng chung cho bảng thay thế và bảng điều chỉnh thông tin: chọn cá nhân hoặc công ty rồi nhập các ô tương ứng. */
@Composable
internal fun BuyerFields(uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit) {
    val company = uiState.buyerIsCompany
    AppSegmentedControl(
        options = listOf(
            BUYER_PERSONAL to stringResource(R.string.m11_einv_buyer_type_personal),
            BUYER_COMPANY to stringResource(R.string.m11_einv_buyer_type_company)
        ),
        selected = uiState.buyerType,
        onSelect = { onEvent(TaxEinvoiceUiEvent.OnReplaceTypeChanged(it)) },
        modifier = Modifier.testTag("einv_buyer_type")
    )
    AppTextField(
        value = uiState.buyerName,
        onValueChange = { onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged(it)) },
        label = stringResource(if (company) R.string.pos_buyer_name else R.string.m11_einv_buyer_contact_name),
        capitalization = KeyboardCapitalization.Words,
        maxLength = 255
    )
    if (company) {
        AppTextField(
            value = uiState.buyerContactName,
            onValueChange = { onEvent(TaxEinvoiceUiEvent.OnReplaceContactNameChanged(it)) },
            label = stringResource(R.string.m11_einv_buyer_contact_name),
            helper = stringResource(R.string.m1_field_optional),
            capitalization = KeyboardCapitalization.Words,
            maxLength = 255
        )
    }
    AppTextField(
        value = uiState.buyerTaxCode,
        onValueChange = { onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged(it)) },
        label = stringResource(R.string.pos_buyer_tax_code),
        helper = if (company) null else stringResource(R.string.m1_field_optional),
        error = if (uiState.buyerTaxCodeInvalid) stringResource(R.string.pos_buyer_tax_code_invalid) else null,
        keyboardType = KeyboardType.Number,
        maxLength = 14
    )
    AppTextField(
        value = uiState.buyerPhone,
        onValueChange = { onEvent(TaxEinvoiceUiEvent.OnReplacePhoneChanged(it)) },
        label = stringResource(R.string.m11_einv_buyer_phone),
        helper = stringResource(R.string.m1_field_optional),
        error = if (uiState.buyerPhoneInvalid) stringResource(R.string.m11_einv_buyer_phone_invalid) else null,
        keyboardType = KeyboardType.Phone,
        maxLength = 16
    )
    AppTextField(
        value = uiState.buyerAddress,
        onValueChange = { onEvent(TaxEinvoiceUiEvent.OnReplaceAddressChanged(it)) },
        label = stringResource(R.string.pos_buyer_address),
        helper = stringResource(R.string.m1_field_optional),
        maxLength = 500
    )
    AppTextField(
        value = uiState.buyerEmail,
        onValueChange = { onEvent(TaxEinvoiceUiEvent.OnReplaceEmailChanged(it)) },
        label = stringResource(R.string.pos_buyer_email),
        helper = stringResource(R.string.m1_field_optional),
        error = if (uiState.buyerEmailInvalid) stringResource(R.string.pos_buyer_email_invalid) else null,
        keyboardType = KeyboardType.Email,
        maxLength = 255
    )
    if (uiState.buyerIncomplete && !uiState.buyerTaxCodeInvalid) {
        Text(stringResource(R.string.m11_einv_replace_buyer_incomplete), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** Thẻ "Điều chỉnh thông tin": giải thích khi nào dùng và nút mở bảng nhập người mua đúng. Chỉ dựng với hóa đơn bán gốc đã phát hành. */
@Composable
fun AdjustInfoCard(uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_einv_adjust_card), icon = Icons.Default.EditNote, modifier = modifier) {
        Text(
            stringResource(R.string.m11_einv_adjust_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppOutlinedButton(
            text = stringResource(R.string.m11_einv_btn_adjust),
            onClick = { onEvent(TaxEinvoiceUiEvent.OnAdjustOpen) },
            enabled = uiState.canOpenAdjust,
            legibleDisabled = true,
            modifier = Modifier.testTag("einv_adjust_open")
        )
    }
}

/** Bảng đáy điều chỉnh thông tin: người mua đúng đầy đủ và một dòng nội dung in trên hóa đơn. */
@Composable
fun AdjustInfoSheet(uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit) {
    AppBottomSheet(
        title = stringResource(R.string.m11_einv_adjust_sheet_title),
        onDismiss = { onEvent(TaxEinvoiceUiEvent.OnAdjustDismiss) },
        footer = {
            AppPrimaryButton(
                text = stringResource(if (uiState.isAdjusting) R.string.m11_einv_adjust_busy else R.string.m11_einv_adjust_confirm),
                onClick = { onEvent(TaxEinvoiceUiEvent.OnAdjustConfirm) },
                enabled = uiState.adjustEnabled,
                loading = uiState.isAdjusting,
                legibleDisabled = true,
                modifier = Modifier.testTag("einv_adjust_confirm")
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.testTag("einv_adjust_sheet")) {
            BuyerFields(uiState, onEvent)
            AppTextField(
                value = uiState.adjustNote,
                onValueChange = { onEvent(TaxEinvoiceUiEvent.OnAdjustNoteChanged(it)) },
                label = stringResource(R.string.m11_einv_adjust_note_label),
                maxLength = 200
            )
            uiState.adjustError?.let {
                Text(
                    stringResource(it.adjustMessageRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = PosSpacing.xs).testTag("einv_adjust_error")
                )
            }
        }
    }
}

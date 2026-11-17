package com.pos.tax.reconciliation.ui.feature.tax.declaration.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.accentColor
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxOverdueChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxWarningList
import com.pos.tax.reconciliation.ui.feature.tax.components.WARNING_SOURCE_CHANGED
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.declaration.TaxDeclarationUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.declaration.TaxDeclarationUiState
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Biểu ngữ theo biến thể: xem thử, nháp, dữ liệu nguồn đổi sau khi chốt, và khối "chặn" (có cảnh báo BLOCKING). */
@Composable
fun DeclarationBanners(state: TaxDeclarationUiState, d: TaxDeclaration) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        when {
            state.isPreview -> BannerCard(R.string.m11_decl_banner_preview, ChipTone.Neutral)
            state.isDraft -> BannerCard(R.string.m11_decl_banner_draft, ChipTone.Warning)
            (state.isFinalized || state.isSubmitted) && d.sourceChanged == true -> BannerCard(R.string.m11_decl_banner_source_changed, ChipTone.Warning)
        }
        if (d.blocked) {
            AppSurfaceCard(tone = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                    Text(
                        stringResource(R.string.m11_decl_banner_blocked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun BannerCard(messageRes: Int, tone: ChipTone) {
    val accent = tone.accentColor()
    AppSurfaceCard(tone = accent.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(PosSpacing.m), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Icon(Icons.Default.Info, contentDescription = null, tint = accent)
            Text(stringResource(messageRes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Thẻ tóm tắt: doanh thu, GTGT, TNCN, giảm TNCN, nộp thừa, hạn nộp (+ QUÁ HẠN). Số lấy nguyên từ máy chủ. */
@Composable
fun DeclarationSummaryCard(d: TaxDeclaration, today: VnDate, modifier: Modifier = Modifier) {
    val dash = stringResource(R.string.m11_placeholder_none)
    val item = d.item
    AppSurfaceCard(modifier = modifier.fillMaxWidth(), raised = true) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            SummaryRow(stringResource(R.string.m11_decl_revenue), formatTaxMoney(item.revenueTotal, dash), large = true)
            if (d.periodType == TaxPeriodType.QUARTER) {
                SummaryRow(stringResource(R.string.m11_decl_vat), formatTaxMoney(item.vatPayable, dash))
            }
            if (d.periodType != TaxPeriodType.ANNUAL_NOTICE) {
                SummaryRow(stringResource(R.string.m11_decl_pit), formatTaxMoney(item.pitPayable, dash))
            }
            if (item.pitReductionAmount > 0) SummaryRow(stringResource(R.string.m11_decl_pit_reduction), formatTaxMoney(item.pitReductionAmount, dash))
            val overpaid = item.pitOverpaid
            if (d.periodType == TaxPeriodType.ANNUAL_SETTLEMENT && overpaid != null && overpaid > 0) {
                SummaryRow(stringResource(R.string.m11_decl_overpaid), formatTaxMoney(overpaid, dash))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                item.dueDate?.let { Text(stringResource(R.string.m11_decl_due, it.toDisplay()), style = MaterialTheme.typography.bodyMedium) }
                if (item.isOverdue(today)) TaxOverdueChip()
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, large: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        MoneyText(
            value,
            if (large) MoneyTextStyles.medium() else MoneyTextStyles.row(),
            MaterialTheme.colorScheme.onSurface,
            autoSize = true
        )
    }
}

/** Danh sách cảnh báo của tờ khai, trừ SOURCE_CHANGED (đã có biểu ngữ riêng). */
@Composable
fun DeclarationWarnings(d: TaxDeclaration) {
    TaxWarningList(d.warnings, hideCode = WARNING_SOURCE_CHANGED)
}

/**
 * "Số liệu bạn nhập" của quyết toán nháp: [15] chỉ nhận số thực tế (không điền sẵn số gợi ý), [16] mặc định 0.
 * Người chỉ xem thấy hai ô chỉ đọc.
 */
@Composable
fun DeclarationInputsCard(
    state: TaxDeclarationUiState,
    d: TaxDeclaration,
    focus: FocusRequester,
    onEvent: (TaxDeclarationUiEvent) -> Unit
) {
    val editable = state.inputsEditable
    val missingError = if (state.input15Missing) stringResource(R.string.m11_decl_in15_required) else null
    AppSectionCard(stringResource(R.string.m11_decl_inputs_title), Icons.Default.Edit) {
        if (state.inputsDirty) AppStatusChip(stringResource(R.string.m11_decl_inputs_unsaved), ChipTone.Warning)
        AppTextField(
            value = state.input15,
            onValueChange = { onEvent(TaxDeclarationUiEvent.OnInput15Changed(it)) },
            label = stringResource(R.string.m11_decl_in15_label),
            enabled = editable,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
            maxLength = MoneyInput.MAX_DIGITS,
            thousandsSeparator = true,
            error = state.input15ErrorRes?.let { stringResource(it) } ?: missingError,
            helper = stringResource(R.string.m11_decl_in15_helper),
            modifier = Modifier.focusRequester(focus).testTag("tax_decl_in15")
        )
        d.pitProvisionalSuggested?.let {
            Text(
                stringResource(R.string.m11_decl_in15_suggested, MoneyInput.format(it)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppTextField(
            value = state.input16,
            onValueChange = { onEvent(TaxDeclarationUiEvent.OnInput16Changed(it)) },
            label = stringResource(R.string.m11_decl_in16_label),
            enabled = editable,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
            maxLength = MoneyInput.MAX_DIGITS,
            thousandsSeparator = true,
            error = state.input16ErrorRes?.let { stringResource(it) },
            helper = stringResource(R.string.m11_decl_in16_helper),
            modifier = Modifier.testTag("tax_decl_in16")
        )
    }
}

/** Lưu ý cố định về tạm nộp khi tính theo lợi nhuận và có gợi ý tạm nộp (spec 3.6.1 điều 3). */
@Composable
fun ProvisionalNote(d: TaxDeclaration) {
    if (d.pitMethod != PitMethod.PROFIT_BASED || d.provisionalMode == ProvisionalMode.NONE) return
    Text(stringResource(R.string.m11_decl_prov_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Thông tin phiên bản: bộ luật, phiên bản tính, mã số liệu (8 ký tự đầu), và thời điểm chốt/nộp. */
@Composable
fun DeclarationMeta(d: TaxDeclaration) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MetaText(stringResource(R.string.m11_decl_meta_rule_set, d.ruleSetCode))
        MetaText(stringResource(R.string.m11_decl_meta_engine, d.engineVersion))
        if (d.inputsHash.isNotEmpty()) MetaText(stringResource(R.string.m11_decl_meta_hash, d.inputsHash.take(HASH_PREFIX) + "…"))
        if (d.status == DeclarationStatus.FINALIZED || d.status == DeclarationStatus.SUBMITTED) {
            d.finalizedAt?.let { MetaText(stringResource(R.string.m11_decl_meta_finalized, VnTime.formatDateTime(it))) }
        }
        if (d.status == DeclarationStatus.SUBMITTED) {
            d.submittedAt?.let { MetaText(stringResource(R.string.m11_decl_meta_submitted, VnTime.formatDateTime(it))) }
            d.submissionRef?.let { MetaText(stringResource(R.string.m11_decl_meta_ref, it)) }
        }
    }
}

private const val HASH_PREFIX = 8

@Composable
private fun MetaText(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Khối "Xuất tệp" (chỉ khi đã lưu): nút xuất Excel đối chiếu, dùng được cả khi hết hạn; thiếu gói thì báo gói cao hơn. */
@Composable
fun ExportBlock(state: TaxDeclarationUiState, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    if (state.exportNeedsUpgrade) {
        AppSectionCard(stringResource(R.string.m11_entitlement_title), Icons.Default.WorkspacePremium) {
            Text(stringResource(R.string.m11_entitlement_message), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        AppOutlinedButton(
            text = stringResource(if (state.isExporting) R.string.m11_exp_btn_busy else R.string.m11_exp_btn),
            onClick = { onEvent(TaxDeclarationUiEvent.OnExport) },
            enabled = state.isOnline && !state.isExporting && !state.exportCoolingDown,
            leadingIcon = Icons.Default.Download,
            modifier = Modifier.fillMaxWidth().testTag("tax_decl_export")
        )
        Text(
            stringResource(if (state.isOnline) R.string.m11_exp_note else R.string.m11_exp_needs_network),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}


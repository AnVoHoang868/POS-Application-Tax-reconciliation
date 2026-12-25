package com.pos.tax.reconciliation.ui.feature.tax.declaration.components

import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import com.pos.tax.reconciliation.ui.theme.PosSize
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
import com.pos.tax.reconciliation.ui.feature.tax.declaration.OverpaidAction
import com.pos.tax.reconciliation.ui.common.accentColor
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxOverdueChip
import com.pos.tax.reconciliation.ui.feature.tax.components.WARNING_SOURCE_CHANGED
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.declaration.TaxDeclarationUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.declaration.TaxDeclarationUiState
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSpacing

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
    AppSectionCard(
        stringResource(R.string.m11_decl_inputs_title), Icons.Default.Edit, tonal = true,
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                if (d.hasProvisionalPaidRequired) AppStatusChip(stringResource(R.string.m11_decl_required), ChipTone.Error, accessible = true)
                if (state.inputsDirty) AppStatusChip(stringResource(R.string.m11_decl_inputs_unsaved), ChipTone.Warning, accessible = true)
            }
        }
    ) {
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
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.touch).clickable(role = Role.Button) { open = !open }
    ) {
        Text(
            stringResource(R.string.m11_decl_meta_toggle),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!open) return
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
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

/** Hộ mới ra kinh doanh trong năm: mỗi nửa năm là một thông báo riêng (Nghị định 68 Điều 9 khoản 1), xuất từng tờ. */
@Composable
private fun NoticeHalvesCard(state: TaxDeclarationUiState, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    AppSectionCard(stringResource(R.string.m11_half_title), Icons.Default.Info, tonal = true) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Text(stringResource(R.string.m11_half_body), style = MaterialTheme.typography.bodyMedium)
            state.noticeHalves.forEach { half ->
                val due = half.dueDate.split("-").reversed().joinToString("/")
                AppOutlinedButton(
                    text = stringResource(R.string.m11_half_btn, half.label),
                    onClick = { onEvent(TaxDeclarationUiEvent.OnExportHalf(half.half)) },
                    enabled = state.isOnline && !state.isExporting && !state.exportCoolingDown,
                    modifier = Modifier.fillMaxWidth().testTag("tax_decl_half_${half.half}")
                )
                MetaText(stringResource(R.string.m11_half_due, due))
            }
        }
    }
}

/** Thông báo năm có thuế nộp thừa: hộ chọn hoàn trả hoặc bù trừ (điền vào [49] hoặc [50] của mẫu), kèm hướng dẫn phần phải tự điền. */
@Composable
private fun OverpaidChoice(state: TaxDeclarationUiState, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    var guideOpen by rememberSaveable { mutableStateOf(false) }
    AppSectionCard(stringResource(R.string.m11_over_title), Icons.Default.Info, tonal = true) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Text(
                stringResource(R.string.m11_over_summary, MoneyInput.format(state.overpaidTotal)),
                style = MaterialTheme.typography.bodyMedium
            )
            OverpaidOption(R.string.m11_over_refund, OverpaidAction.REFUND, state, onEvent)
            OverpaidOption(R.string.m11_over_offset, OverpaidAction.OFFSET, state, onEvent)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.touch)
                    .clickable(role = Role.Button) { guideOpen = !guideOpen }.testTag("tax_decl_over_guide")
            ) {
                Text(
                    stringResource(R.string.m11_over_guide_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(if (guideOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            if (guideOpen) {
                Text(
                    stringResource(R.string.m11_over_guide_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OverpaidOption(
    @androidx.annotation.StringRes label: Int, action: OverpaidAction,
    state: TaxDeclarationUiState, onEvent: (TaxDeclarationUiEvent) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.touch)
            .clickable(role = Role.RadioButton) { onEvent(TaxDeclarationUiEvent.OnOverpaidActionChanged(action)) }
            .testTag("tax_decl_over_" + action.code)
    ) {
        RadioButton(selected = state.overpaidAction == action, onClick = null)
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = PosSpacing.s))
    }
}

/** Khối "Xuất tệp" (chỉ khi đã lưu): tờ khai quý xuất Word, loại khác xuất Excel đối chiếu; dùng được cả khi hết hạn, thiếu gói thì báo gói cao hơn. */
@Composable
fun ExportBlock(state: TaxDeclarationUiState, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    if (state.exportNeedsUpgrade) {
        AppSectionCard(stringResource(R.string.m11_entitlement_title), Icons.Default.WorkspacePremium, tonal = true) {
            Text(stringResource(R.string.m11_entitlement_message), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        if (state.showsOverpaidChoice) OverpaidChoice(state, onEvent)
        // A new household files by half-year (ND68 Điều 9); the whole-year form stays only to ask for a surplus back.
        val hasHalves = state.exportsNoticeForm && state.noticeHalves.isNotEmpty()
        val halvesOnly = hasHalves && !state.showsOverpaidChoice
        if (hasHalves) NoticeHalvesCard(state, onEvent)
        if (!halvesOnly) AppOutlinedButton(
            text = stringResource(
                when {
                    state.isExporting -> R.string.m11_exp_btn_busy
                    hasHalves -> R.string.m11_half_btn_refund
                    state.exportsAsWord -> R.string.m11_exp_btn_word
                    else -> R.string.m11_exp_btn
                }
            ),
            onClick = { onEvent(TaxDeclarationUiEvent.OnOpenExport) },
            enabled = state.isOnline && !state.isExporting && !state.exportCoolingDown,
            leadingIcon = Icons.Default.Download,
            modifier = Modifier.fillMaxWidth().testTag("tax_decl_export")
        )
        if (state.exportsPitReductionForm) {
            AppOutlinedButton(
                text = stringResource(R.string.m11_exp_btn_pit_reduction),
                onClick = { onEvent(TaxDeclarationUiEvent.OnExportPitReduction) },
                enabled = state.isOnline && !state.isExporting && !state.exportCoolingDown,
                leadingIcon = Icons.Default.Download,
                modifier = Modifier.fillMaxWidth().testTag("tax_decl_export_pit_reduction")
            )
            Text(
                stringResource(R.string.m11_exp_note_pit_reduction),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.exportsAsWord) TextButton(
            onClick = { onEvent(TaxDeclarationUiEvent.OnOpenGuides) },
            modifier = Modifier.fillMaxWidth().testTag("tax_decl_guides")
        ) { Text(stringResource(R.string.m11_guide_link)) }
        if (!halvesOnly || !state.isOnline) Text(
            stringResource(
                when {
                    !state.isOnline -> R.string.m11_exp_needs_network
                    state.exportsNoticeForm -> R.string.m11_exp_note_word_notice
                    state.exportsAsWord -> R.string.m11_exp_note_word
                    else -> R.string.m11_exp_note
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}


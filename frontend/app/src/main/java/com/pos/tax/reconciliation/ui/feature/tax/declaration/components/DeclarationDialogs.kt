package com.pos.tax.reconciliation.ui.feature.tax.declaration.components

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.ScopeReason
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.VnDateField
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxKeyValueRow
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.components.taxPeriodTitle
import com.pos.tax.reconciliation.ui.feature.tax.components.taxWarningText
import com.pos.tax.reconciliation.ui.feature.tax.declaration.AmendError
import com.pos.tax.reconciliation.ui.feature.tax.declaration.DeclarationDialog
import com.pos.tax.reconciliation.ui.feature.tax.declaration.DeclarationRules
import com.pos.tax.reconciliation.ui.feature.tax.declaration.FinalizeError
import com.pos.tax.reconciliation.ui.feature.tax.declaration.OverpaidAction
import com.pos.tax.reconciliation.ui.feature.tax.declaration.SubmitError
import com.pos.tax.reconciliation.ui.feature.tax.declaration.TaxDeclarationUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.declaration.TaxDeclarationUiState
import com.pos.tax.reconciliation.ui.feature.tax.declaration.industryNameRes
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val MAX_PRODUCTS_SHOWN = 5

/** Chọn hộp thoại đang mở; lỗi hiện trong hộp (Snackbar nằm sau hộp thoại nên không dùng). */
@Composable
fun DeclarationDialogs(state: TaxDeclarationUiState, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    when (val dialog = state.dialog) {
        is DeclarationDialog.Finalize -> FinalizeDialog(dialog, d, onEvent)
        is DeclarationDialog.Submit -> SubmitDialog(dialog, state, d, onEvent)
        is DeclarationDialog.Amend -> AmendDialog(dialog, d, onEvent)
        is DeclarationDialog.ExportCheck -> ExportCheckDialog(dialog, state, d, onEvent)
        is DeclarationDialog.ExportDone -> ExportDoneDialog(dialog, onEvent)
        is DeclarationDialog.Guides -> GuidesDialog(dialog, onEvent)
        null -> Unit
    }
}

/** Nội dung của một biến thể lỗi: biểu tượng, tông, tiêu đề ngắn và câu giải thích (nghĩa luôn có chữ, không chỉ màu). */
private class DialogNote(val icon: ImageVector, val tone: ChipTone, val title: Int?, val message: String)

// ---- Xuất tệp Word: bảng "Trước khi xuất" ----

@Composable
private fun ExportCheckDialog(
    dialog: DeclarationDialog.ExportCheck, state: TaxDeclarationUiState, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit
) {
    val notice = state.exportsNoticeForm
    val refund = state.showsOverpaidChoice && state.overpaidAction == OverpaidAction.REFUND
    AppDialog(
        title = stringResource(R.string.m11_expchk_title),
        onDismiss = { onEvent(TaxDeclarationUiEvent.OnDismissDialog) },
        icon = Icons.Default.Download,
        confirmLabel = stringResource(R.string.m11_expchk_confirm),
        onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmExport) },
        dismissLabel = stringResource(R.string.common_cancel)
    ) {
        DialogMessage(stringResource(R.string.m11_expchk_file, d.item.formCode, taxPeriodTitle(d.item)))
        if (state.isDraft) TaxAlertCard(
            tone = ChipTone.Warning, icon = Icons.Default.WarningAmber,
            title = stringResource(R.string.m11_expchk_draft_title), message = stringResource(R.string.m11_expchk_draft_msg)
        )
        if (dialog.locationMissing) TaxAlertCard(
            tone = ChipTone.Warning, icon = Icons.Default.WarningAmber,
            title = stringResource(R.string.m11_expchk_loc_title), message = stringResource(R.string.m11_expchk_loc_msg),
            action = {
                // No side padding so the link lines up with the text above it.
                TextButton(
                    onClick = {
                        onEvent(TaxDeclarationUiEvent.OnDismissDialog)
                        onEvent(TaxDeclarationUiEvent.OnOpenProfile)
                    },
                    contentPadding = PaddingValues(0.dp)
                ) { Text(stringResource(R.string.m11_expchk_loc_action), fontWeight = FontWeight.SemiBold) }
            }
        )
        if (state.showsOverpaidChoice) DialogMessage(
            stringResource(if (state.overpaidAction == OverpaidAction.REFUND) R.string.m11_expchk_refund else R.string.m11_expchk_offset)
        )
        Text(stringResource(R.string.m11_expchk_todo_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (!notice) DialogMessage("• " + stringResource(R.string.m11_expchk_todo_bc))
        if (refund) DialogMessage("• " + stringResource(R.string.m11_expchk_todo_account))
        DialogMessage("• " + stringResource(R.string.m11_expchk_todo_sign))
        if (state.exportsPitReductionForm) {
            AppOutlinedButton(
                text = stringResource(R.string.m11_expchk_both),
                onClick = { onEvent(TaxDeclarationUiEvent.OnConfirmExportBoth) },
                leadingIcon = Icons.Default.Download
            )
            DialogMessage(stringResource(R.string.m11_expchk_both_hint))
        }
    }
}

// ---- D1: Chốt tờ khai ----

@Composable
private fun FinalizeDialog(dialog: DeclarationDialog.Finalize, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    val dismiss = { onEvent(TaxDeclarationUiEvent.OnDismissDialog) }
    val title = stringResource(R.string.m11_fin_title, taxPeriodTitle(d.item))
    val error = dialog.error
    val close = stringResource(R.string.m11_fin_close)
    val cancel = stringResource(R.string.common_cancel)
    val icon = Icons.Default.Lock
    when (error) {
        null -> AppDialog(
            title = title, onDismiss = dismiss, icon = icon,
            confirmLabel = stringResource(R.string.m11_fin_confirm), onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmFinalize) },
            dismissLabel = cancel, loading = dialog.loading
        ) { FinalizeSummary(d) }
        FinalizeError.Stale -> AppDialog(
            title = title, onDismiss = dismiss, icon = Icons.Default.Refresh,
            confirmLabel = stringResource(R.string.m11_fin_recompute), onConfirm = { onEvent(TaxDeclarationUiEvent.OnFinalizeRecompute) },
            dismissLabel = cancel
        ) { Note(DialogNote(Icons.Default.Refresh, ChipTone.Warning, R.string.m11_fin_stale_title, stringResource(R.string.m11_fin_err_stale))) }
        FinalizeError.Network -> AppDialog(
            title = title, onDismiss = dismiss, icon = Icons.Default.WifiOff,
            confirmLabel = stringResource(R.string.m11_retry), onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmFinalize) },
            dismissLabel = cancel
        ) { Note(DialogNote(Icons.Default.WifiOff, ChipTone.Neutral, R.string.m11_fin_network_title, stringResource(R.string.m11_fin_err_network))) }
        is FinalizeError.ProfileRequired -> AppDialog(
            title = title, onDismiss = dismiss, icon = Icons.Default.Assignment,
            confirmLabel = stringResource(R.string.m11_fin_open_profile), onConfirm = { onEvent(TaxDeclarationUiEvent.OnDialogOpenProfile(error.year)) },
            dismissLabel = close
        ) { Note(DialogNote(Icons.Default.Assignment, ChipTone.Info, R.string.m11_fin_profile_title, stringResource(R.string.m11_fin_err_profile))) }
        FinalizeError.NotFound -> AppDialog(
            title = title, onDismiss = dismiss, icon = Icons.Default.ErrorOutline,
            confirmLabel = close, onConfirm = { onEvent(TaxDeclarationUiEvent.OnDialogBackToList) }
        ) { Note(DialogNote(Icons.Default.ErrorOutline, ChipTone.Neutral, null, stringResource(R.string.m11_fin_err_not_found))) }
        is FinalizeError.OutOfScope -> AppDialog(title = title, onDismiss = dismiss, icon = Icons.Default.Block, confirmLabel = close, onConfirm = dismiss) {
            OutOfScopeContent(error)
        }
        is FinalizeError.ScopeOut -> AppDialog(title = title, onDismiss = dismiss, icon = Icons.Default.Block, confirmLabel = close, onConfirm = dismiss) {
            Note(DialogNote(Icons.Default.Block, ChipTone.Warning, R.string.m11_fin_scope_title, stringResource(scopeFinalizeRes(error.reason))))
        }
        FinalizeError.ProfitUnsupported -> AppDialog(title = title, onDismiss = dismiss, icon = Icons.Default.Block, confirmLabel = close, onConfirm = dismiss) {
            Note(DialogNote(Icons.Default.Block, ChipTone.Warning, R.string.m11_fin_scope_title, stringResource(R.string.m11_fin_err_profit_unsupported)))
        }
        is FinalizeError.PeriodNotEnded -> AppDialog(title = title, onDismiss = dismiss, icon = Icons.Default.Event, confirmLabel = close, onConfirm = dismiss) {
            val firstDay = error.firstDay ?: TaxPeriodRules.firstFinalizableDay(d.item.taxYear, d.periodType, d.item.periodNo)
            Note(DialogNote(Icons.Default.Event, ChipTone.Info, R.string.m11_fin_period_title, stringResource(R.string.m11_fin_err_period, firstDay.toDisplay())))
        }
        FinalizeError.AlreadyFinalized -> AppDialog(title = title, onDismiss = dismiss, icon = Icons.Default.Lock, confirmLabel = close, onConfirm = dismiss) {
            Note(DialogNote(Icons.Default.Lock, ChipTone.Neutral, null, stringResource(R.string.m11_fin_err_already)))
        }
        FinalizeError.NotApplicable -> AppDialog(title = title, onDismiss = dismiss, icon = Icons.Default.Info, confirmLabel = close, onConfirm = dismiss) {
            Note(DialogNote(Icons.Default.Info, ChipTone.Neutral, null, stringResource(R.string.m11_fin_err_not_applicable)))
        }
        is FinalizeError.Generic -> AppDialog(title = title, onDismiss = dismiss, icon = Icons.Default.ErrorOutline, confirmLabel = close, onConfirm = dismiss) {
            Note(DialogNote(Icons.Default.ErrorOutline, ChipTone.Error, null, stringResource(error.messageRes)))
        }
    }
}

/** Câu "ngoài phạm vi" khi chốt: lý do FORCED_OVER_3B có câu riêng, lý do khác dùng câu chung. */
private fun scopeFinalizeRes(reason: String?): Int =
    if (reason == ScopeReason.FORCED_OVER_3B) R.string.m11_fin_err_scope_out else R.string.m11_new_err_scope_out

@Composable
private fun Note(note: DialogNote) {
    TaxAlertCard(tone = note.tone, icon = note.icon, message = note.message, title = note.title?.let { stringResource(it) })
}

/** Tóm tắt trong hộp chốt: thẻ nhỏ các hàng nhãn-số căn phải, chip số cảnh báo còn lại, và câu hệ quả có khung khóa. */
@Composable
private fun FinalizeSummary(d: TaxDeclaration) {
    val dash = stringResource(R.string.m11_placeholder_none)
    val warningsLeft = d.warnings.count { it.severity != WarningSeverity.INFO }
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(PosSpacing.m))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = PosSpacing.m)
        ) {
            val known = d.item.payableKnown
            TaxKeyValueRow(stringResource(R.string.m11_decl_revenue), formatTaxMoney(d.item.revenueTotal, dash))
            if (d.periodType == TaxPeriodType.QUARTER) TaxKeyValueRow(stringResource(R.string.m11_decl_vat), if (known) formatTaxMoney(d.item.vatPayable, dash) else dash)
            if (d.periodType != TaxPeriodType.ANNUAL_NOTICE) {
                TaxKeyValueRow(stringResource(R.string.m11_decl_pit), if (known) formatTaxMoney(d.item.pitPayable, dash) else dash, divider = false)
            }
        }
        if (warningsLeft > 0) AppStatusChip(stringResource(R.string.m11_fin_warnings_left, warningsLeft), ChipTone.Warning, icon = Icons.Default.WarningAmber, accessible = true)
        TaxAlertCard(ChipTone.Info, Icons.Default.Lock, stringResource(R.string.m11_fin_message))
    }
}

/** Phần ngoài phạm vi: câu giải thích, các cảnh báo CHẶN CHỐT và tối đa 5 sản phẩm (tên, ngành). */
@Composable
private fun OutOfScopeContent(error: FinalizeError.OutOfScope) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        Note(DialogNote(Icons.Default.Block, ChipTone.Warning, R.string.m11_fin_scope_title, stringResource(R.string.m11_fin_err_scope)))
        error.warnings.forEach { Text(taxWarningText(it), style = MaterialTheme.typography.bodyMedium) }
        if (error.products.isNotEmpty()) {
            Text(stringResource(R.string.m11_fin_err_scope_products), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            error.products.take(MAX_PRODUCTS_SHOWN).forEach { p ->
                val industry = industryNameRes(p.industryCode)?.let { stringResource(it) } ?: p.industryCode
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                    Box(Modifier.size(PosSpacing.s).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
                    Text(stringResource(R.string.m11_ov_unsupported_item, p.name, industry), style = MaterialTheme.typography.bodyMedium)
                }
            }
            val more = error.products.size - MAX_PRODUCTS_SHOWN
            if (more > 0) Text(stringResource(R.string.m11_ov_unsupported_more, more), style = MaterialTheme.typography.labelMedium)
        }
    }
}

// ---- D2: Ghi nhận đã nộp ----

@Composable
private fun SubmitDialog(dialog: DeclarationDialog.Submit, state: TaxDeclarationUiState, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    val dismiss = { onEvent(TaxDeclarationUiEvent.OnDismissDialog) }
    val network = dialog.error == SubmitError.Network
    val finalizedDate = VnTime.dateOf(d.finalizedAt)
    val dash = stringResource(R.string.m11_placeholder_none)
    val refMissing = dialog.ref.isBlank()
    AppDialog(
        title = stringResource(R.string.m11_sub_title),
        onDismiss = dismiss,
        icon = Icons.Default.CheckCircle,
        confirmLabel = stringResource(if (network) R.string.m11_retry else R.string.m11_sub_confirm),
        onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmSubmit) },
        dismissLabel = stringResource(R.string.common_cancel),
        loading = dialog.loading,
        confirmEnabled = !refMissing && state.writeEnabled
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.padding(top = PosSpacing.xs)) {
            // Dòng tóm tắt: kỳ nào, phải nộp bao nhiêu (chỉ dữ liệu sẵn có).
            val payable = if (d.item.payableKnown) d.item.totalPayable ?: (d.item.vatPayable + d.item.pitPayable) else null
            Text(
                stringResource(R.string.m11_sub_summary, taxPeriodTitle(d.item), formatTaxMoney(payable, dash)),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
            if (d.sourceChanged == true) {
                TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_sub_source_changed))
            }
            VnDateField(
                label = stringResource(R.string.m11_sub_date_label),
                value = dialog.date,
                minDate = finalizedDate,
                maxDate = state.today,
                onPicked = { onEvent(TaxDeclarationUiEvent.OnSubmitDateChanged(it)) },
                error = dialog.dateErrorRes?.let { stringResource(it) }
            )
            AppTextField(
                value = dialog.ref,
                onValueChange = { onEvent(TaxDeclarationUiEvent.OnSubmitRefChanged(it)) },
                label = stringResource(R.string.m11_sub_ref_label),
                maxLength = DeclarationRules.MAX_SUBMISSION_REF,
                imeAction = ImeAction.Done,
                error = dialog.refErrorRes?.let { stringResource(it) },
                helper = stringResource(R.string.m11_sub_ref_helper)
            )
            if (refMissing) AppStatusChip(stringResource(R.string.m11_sub_why_ref), ChipTone.Neutral, icon = Icons.Default.Info, accessible = true)
            dialog.error?.let { SubmitErrorNote(it) }
        }
    }
}

@Composable
private fun SubmitErrorNote(error: SubmitError) {
    val (res, tone) = when (error) {
        SubmitError.NotLatest -> R.string.m11_sub_err_latest to ChipTone.Warning
        SubmitError.NotFinalized -> R.string.m11_sub_err_not_finalized to ChipTone.Warning
        SubmitError.AlreadySubmittedDifferently -> R.string.m11_sub_err_already to ChipTone.Warning
        SubmitError.Network -> R.string.m11_sub_err_network to ChipTone.Neutral
        is SubmitError.Generic -> error.messageRes to ChipTone.Error
    }
    TaxAlertCard(tone, if (tone == ChipTone.Neutral) Icons.Default.WifiOff else Icons.Default.ErrorOutline, stringResource(res))
}

// ---- D3: Lập bản bổ sung ----

@Composable
private fun AmendDialog(dialog: DeclarationDialog.Amend, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    val dismiss = { onEvent(TaxDeclarationUiEvent.OnDismissDialog) }
    val title = stringResource(R.string.m11_amend_title)
    val close = stringResource(R.string.m11_fin_close)
    val icon = Icons.Default.History
    when (val error = dialog.error) {
        null -> AppDialog(
            title = title, onDismiss = dismiss, icon = icon,
            confirmLabel = stringResource(R.string.m11_amend_confirm), onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmAmend) },
            dismissLabel = stringResource(R.string.common_cancel), loading = dialog.loading
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                DialogMessage(stringResource(R.string.m11_amend_message, d.amendmentNo + 1, taxPeriodTitle(d.item)))
                TaxAlertCard(ChipTone.Warning, Icons.Default.History, stringResource(R.string.m11_amend_replace_note))
            }
        }
        AmendError.DraftExists -> AppDialog(
            title = title, onDismiss = dismiss, icon = icon,
            confirmLabel = stringResource(R.string.m11_amend_open_list), onConfirm = { onEvent(TaxDeclarationUiEvent.OnDialogBackToList) },
            dismissLabel = close
        ) { Note(DialogNote(Icons.Default.Info, ChipTone.Warning, null, stringResource(R.string.m11_amend_err_draft))) }
        is AmendError.NotLatest -> {
            val latestId = error.latestId
            AppDialog(
                title = title, onDismiss = dismiss, icon = icon,
                confirmLabel = if (latestId != null) stringResource(R.string.m11_amend_open_latest) else close,
                onConfirm = { if (latestId != null) onEvent(TaxDeclarationUiEvent.OnDialogOpenLatest(latestId)) else dismiss() },
                dismissLabel = if (latestId != null) close else null
            ) {
                val text = error.latestAmendmentNo?.let { stringResource(R.string.m11_amend_err_latest, it) }
                    ?: stringResource(R.string.m11_amend_err_latest_plain)
                Note(DialogNote(Icons.Default.History, ChipTone.Warning, null, text))
            }
        }
        is AmendError.ProfileRequired -> AppDialog(
            title = title, onDismiss = dismiss, icon = Icons.Default.Assignment,
            confirmLabel = stringResource(R.string.m11_fin_open_profile), onConfirm = { onEvent(TaxDeclarationUiEvent.OnDialogOpenProfile(error.year)) },
            dismissLabel = close
        ) { Note(DialogNote(Icons.Default.Assignment, ChipTone.Info, R.string.m11_fin_profile_title, stringResource(R.string.m11_fin_err_profile))) }
        AmendError.Network -> AppDialog(
            title = title, onDismiss = dismiss, icon = Icons.Default.WifiOff,
            confirmLabel = stringResource(R.string.m11_retry), onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmAmend) },
            dismissLabel = stringResource(R.string.common_cancel)
        ) { Note(DialogNote(Icons.Default.WifiOff, ChipTone.Neutral, R.string.m11_fin_network_title, stringResource(R.string.m11_fin_err_network))) }
        is AmendError.Generic -> AppDialog(title = title, onDismiss = dismiss, icon = Icons.Default.ErrorOutline, confirmLabel = close, onConfirm = dismiss) {
            Note(DialogNote(Icons.Default.ErrorOutline, ChipTone.Error, null, stringResource(error.messageRes)))
        }
    }
}


/** Success dialog after a Word export: how to file the exported form and what to do afterwards. */
@Composable
private fun ExportDoneDialog(dialog: DeclarationDialog.ExportDone, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    AppDialog(
        title = stringResource(R.string.m11_expdone_title),
        onDismiss = { onEvent(TaxDeclarationUiEvent.OnDismissDialog) },
        icon = Icons.Default.CheckCircle,
        confirmLabel = stringResource(R.string.m11_expdone_guide),
        onConfirm = { onEvent(TaxDeclarationUiEvent.OnOpenGuides) },
        dismissLabel = stringResource(R.string.m11_guide_close)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(stringResource(R.string.m11_expdone_check), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.m11_expdone_file), style = MaterialTheme.typography.bodyMedium)
            if (dialog.finalized) Text(
                stringResource(R.string.m11_expdone_record),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Lists the eTax Mobile how-to articles; tapping one opens it in the browser. */
@Composable
private fun GuidesDialog(dialog: DeclarationDialog.Guides, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    AppDialog(
        title = stringResource(R.string.m11_etaxguide_title),
        onDismiss = { onEvent(TaxDeclarationUiEvent.OnDismissDialog) },
        icon = Icons.AutoMirrored.Filled.OpenInNew,
        confirmLabel = stringResource(R.string.m11_guide_close),
        onConfirm = { onEvent(TaxDeclarationUiEvent.OnDismissDialog) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Text(stringResource(R.string.m11_guide_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            dialog.guides.forEach { g ->
                TextButton(onClick = { onEvent(TaxDeclarationUiEvent.OnOpenGuide(g.url)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(g.title, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
            }
        }
    }
}

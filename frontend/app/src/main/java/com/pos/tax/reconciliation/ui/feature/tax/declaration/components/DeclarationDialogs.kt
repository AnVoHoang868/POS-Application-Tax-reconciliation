package com.pos.tax.reconciliation.ui.feature.tax.declaration.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.VnDateField
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.components.taxPeriodTitle
import com.pos.tax.reconciliation.ui.feature.tax.components.taxWarningText
import com.pos.tax.reconciliation.ui.feature.tax.declaration.AmendError
import com.pos.tax.reconciliation.ui.feature.tax.declaration.DeclarationDialog
import com.pos.tax.reconciliation.ui.feature.tax.declaration.DeclarationRules
import com.pos.tax.reconciliation.ui.feature.tax.declaration.FinalizeError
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
        null -> Unit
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
    when (error) {
        null -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = stringResource(R.string.m11_fin_confirm), onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmFinalize) },
            dismissLabel = cancel, loading = dialog.loading
        ) { FinalizeSummary(d) }
        FinalizeError.Stale -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = stringResource(R.string.m11_fin_recompute), onConfirm = { onEvent(TaxDeclarationUiEvent.OnFinalizeRecompute) },
            dismissLabel = cancel
        ) { DialogMessage(stringResource(R.string.m11_fin_err_stale)) }
        FinalizeError.Network -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = stringResource(R.string.m11_retry), onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmFinalize) },
            dismissLabel = cancel
        ) { DialogMessage(stringResource(R.string.m11_fin_err_network)) }
        is FinalizeError.ProfileRequired -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = stringResource(R.string.m11_fin_open_profile), onConfirm = { onEvent(TaxDeclarationUiEvent.OnDialogOpenProfile(error.year)) },
            dismissLabel = close
        ) { DialogMessage(stringResource(R.string.m11_fin_err_profile)) }
        FinalizeError.NotFound -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = close, onConfirm = { onEvent(TaxDeclarationUiEvent.OnDialogBackToList) }
        ) { DialogMessage(stringResource(R.string.m11_fin_err_not_found)) }
        is FinalizeError.OutOfScope -> AppDialog(title = title, onDismiss = dismiss, confirmLabel = close, onConfirm = dismiss) {
            OutOfScopeContent(error)
        }
        is FinalizeError.PeriodNotEnded -> AppDialog(title = title, onDismiss = dismiss, confirmLabel = close, onConfirm = dismiss) {
            val firstDay = error.firstDay ?: TaxPeriodRules.firstFinalizableDay(d.item.taxYear, d.periodType, d.item.periodNo)
            DialogMessage(stringResource(R.string.m11_fin_err_period, firstDay.toDisplay()))
        }
        FinalizeError.AlreadyFinalized -> AppDialog(title = title, onDismiss = dismiss, confirmLabel = close, onConfirm = dismiss) {
            DialogMessage(stringResource(R.string.m11_fin_err_already))
        }
        FinalizeError.NotApplicable -> AppDialog(title = title, onDismiss = dismiss, confirmLabel = close, onConfirm = dismiss) {
            DialogMessage(stringResource(R.string.m11_fin_err_not_applicable))
        }
        is FinalizeError.Generic -> AppDialog(title = title, onDismiss = dismiss, confirmLabel = close, onConfirm = dismiss) {
            DialogMessage(stringResource(error.messageRes))
        }
    }
}

/** Tóm tắt trong hộp chốt: doanh thu, thuế, số cảnh báo còn lại (mức WARNING trở lên) và câu cảnh báo khóa số liệu. */
@Composable
private fun FinalizeSummary(d: TaxDeclaration) {
    val dash = stringResource(R.string.m11_placeholder_none)
    val warningsLeft = d.warnings.count { it.severity != WarningSeverity.INFO }
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
        SummaryLine(stringResource(R.string.m11_decl_revenue), formatTaxMoney(d.item.revenueTotal, dash))
        if (d.periodType == TaxPeriodType.QUARTER) SummaryLine(stringResource(R.string.m11_decl_vat), formatTaxMoney(d.item.vatPayable, dash))
        if (d.periodType != TaxPeriodType.ANNUAL_NOTICE) SummaryLine(stringResource(R.string.m11_decl_pit), formatTaxMoney(d.item.pitPayable, dash))
        if (warningsLeft > 0) {
            Text(
                stringResource(R.string.m11_fin_warnings_left, warningsLeft),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
        DialogMessage(stringResource(R.string.m11_fin_message))
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Text("$label: $value", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
}

/** Phần ngoài phạm vi: câu giải thích, các cảnh báo CHẶN CHỐT và tối đa 5 sản phẩm (tên, ngành). */
@Composable
private fun OutOfScopeContent(error: FinalizeError.OutOfScope) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        DialogMessage(stringResource(R.string.m11_fin_err_scope))
        error.warnings.forEach { Text(taxWarningText(it), style = MaterialTheme.typography.bodyMedium) }
        if (error.products.isNotEmpty()) {
            Text(stringResource(R.string.m11_fin_err_scope_products), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            error.products.take(MAX_PRODUCTS_SHOWN).forEach { p ->
                val industry = industryNameRes(p.industryCode)?.let { stringResource(it) } ?: p.industryCode
                Text(stringResource(R.string.m11_ov_unsupported_item, p.name, industry), style = MaterialTheme.typography.bodyMedium)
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
    AppDialog(
        title = stringResource(R.string.m11_sub_title),
        onDismiss = dismiss,
        confirmLabel = stringResource(if (network) R.string.m11_retry else R.string.m11_sub_confirm),
        onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmSubmit) },
        dismissLabel = stringResource(R.string.common_cancel),
        loading = dialog.loading,
        confirmEnabled = dialog.ref.isNotBlank() && state.writeEnabled
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.padding(top = PosSpacing.xs)) {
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
            dialog.error?.let { SubmitErrorText(it) }
        }
    }
}

@Composable
private fun SubmitErrorText(error: SubmitError) {
    val res = when (error) {
        SubmitError.NotLatest -> R.string.m11_sub_err_latest
        SubmitError.NotFinalized -> R.string.m11_sub_err_not_finalized
        SubmitError.AlreadySubmittedDifferently -> R.string.m11_sub_err_already
        SubmitError.Network -> R.string.m11_sub_err_network
        is SubmitError.Generic -> error.messageRes
    }
    Text(stringResource(res), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

// ---- D3: Lập bản bổ sung ----

@Composable
private fun AmendDialog(dialog: DeclarationDialog.Amend, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    val dismiss = { onEvent(TaxDeclarationUiEvent.OnDismissDialog) }
    val title = stringResource(R.string.m11_amend_title)
    val close = stringResource(R.string.m11_fin_close)
    when (val error = dialog.error) {
        null -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = stringResource(R.string.m11_amend_confirm), onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmAmend) },
            dismissLabel = stringResource(R.string.common_cancel), loading = dialog.loading
        ) { DialogMessage(stringResource(R.string.m11_amend_message, d.amendmentNo + 1, taxPeriodTitle(d.item))) }
        AmendError.DraftExists -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = stringResource(R.string.m11_amend_open_list), onConfirm = { onEvent(TaxDeclarationUiEvent.OnDialogBackToList) },
            dismissLabel = close
        ) { DialogMessage(stringResource(R.string.m11_amend_err_draft)) }
        is AmendError.NotLatest -> {
            val latestId = error.latestId
            AppDialog(
                title = title, onDismiss = dismiss,
                confirmLabel = if (latestId != null) stringResource(R.string.m11_amend_open_latest) else close,
                onConfirm = { if (latestId != null) onEvent(TaxDeclarationUiEvent.OnDialogOpenLatest(latestId)) else dismiss() },
                dismissLabel = if (latestId != null) close else null
            ) {
                val text = error.latestAmendmentNo?.let { stringResource(R.string.m11_amend_err_latest, it) }
                    ?: stringResource(R.string.m11_amend_err_latest_plain)
                DialogMessage(text)
            }
        }
        is AmendError.ProfileRequired -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = stringResource(R.string.m11_fin_open_profile), onConfirm = { onEvent(TaxDeclarationUiEvent.OnDialogOpenProfile(error.year)) },
            dismissLabel = close
        ) { DialogMessage(stringResource(R.string.m11_fin_err_profile)) }
        AmendError.Network -> AppDialog(
            title = title, onDismiss = dismiss,
            confirmLabel = stringResource(R.string.m11_retry), onConfirm = { onEvent(TaxDeclarationUiEvent.OnConfirmAmend) },
            dismissLabel = stringResource(R.string.common_cancel)
        ) { DialogMessage(stringResource(R.string.m11_fin_err_network)) }
        is AmendError.Generic -> AppDialog(title = title, onDismiss = dismiss, confirmLabel = close, onConfirm = dismiss) {
            DialogMessage(stringResource(error.messageRes))
        }
    }
}

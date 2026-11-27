package com.pos.tax.reconciliation.ui.feature.reconciliation.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.reconciliation.NonRevenueReason
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementLimits
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.common.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.actionHintRes
import com.pos.tax.reconciliation.ui.feature.reconciliation.actionLabelRes
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.ReconDetailUiEvent
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.ReconDetailUiState
import com.pos.tax.reconciliation.ui.feature.reconciliation.reasonLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** The allowed actions of the server, one tappable card each (dimmed when writing is not possible). */
@Composable
fun ActionChooser(actions: List<ResolutionAction>, enabled: Boolean, onSelect: (ResolutionAction) -> Unit, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = modifier.fillMaxWidth().testTag("recon_actions")) {
        Text(stringResource(R.string.m10_rec_detail_actions), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        actions.forEach { action ->
            AppSurfaceCard(
                modifier = Modifier.fillMaxWidth().testTag("recon_action_${action.code}"),
                onClick = if (enabled) ({ onSelect(action) }) else null
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(horizontal = PosSpacing.l, vertical = PosSpacing.m),
                    verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)
                ) {
                    Text(
                        stringResource(actionLabelRes(action)),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA)
                    )
                    Text(stringResource(actionHintRes(action)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (!enabled) {
            Text(stringResource(R.string.m10_rec_detail_write_blocked), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Form of the chosen action: the choice it needs (payment, category or reason) and the required note. */
@Composable
fun ResolveForm(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit, modifier: Modifier = Modifier) {
    val action = state.action ?: return
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = modifier.fillMaxWidth().testTag("recon_resolve_form")) {
        Text(stringResource(actionLabelRes(action)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        when (action) {
            ResolutionAction.MATCH_TO_PAYMENT -> SuggestionPicker(state, onEvent)
            ResolutionAction.RECORD_OTHER_INCOME -> CategoryPicker(state, onEvent)
            ResolutionAction.CLASSIFY_NON_REVENUE -> ReasonPicker(state, onEvent)
            ResolutionAction.REFUND_CUSTOMER, ResolutionAction.COLLECT_REMAINDER ->
                Text(stringResource(actionHintRes(action)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppTextField(
            value = state.note,
            onValueChange = { onEvent(ReconDetailUiEvent.OnNoteChanged(it)) },
            label = stringResource(R.string.m10_rec_note_label),
            helper = stringResource(R.string.m10_rec_note_helper) + " (" +
                stringResource(R.string.m10_rec_note_counter, state.note.length, StatementLimits.NOTE_MAX) + ")",
            enabled = !state.submitting,
            maxLength = StatementLimits.NOTE_MAX,
            singleLine = false,
            minLines = 3,
            imeAction = ImeAction.Default,
            modifier = Modifier.heightIn(min = PosSize.reconNoteMinHeight).testTag("recon_note")
        )
    }
}

@Composable
private fun SuggestionPicker(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    val suggestions = state.detail?.suggestions.orEmpty()
    PickerTitle(R.string.m10_rec_suggestions_title)
    if (suggestions.isEmpty()) {
        Text(stringResource(R.string.m10_rec_suggestions_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("recon_suggestions_empty"))
    }
    suggestions.forEach { s ->
        SheetOptionRow(
            text = stringResource(R.string.m10_rec_row_invoice, s.invoiceCode) + " - " + MoneyInput.format(s.paymentAmount),
            selected = state.paymentId == s.id,
            onClick = { onEvent(ReconDetailUiEvent.OnPickPayment(s.id)) },
            supporting = stringResource(R.string.m10_rec_suggestion_supporting, s.transferCode.orEmpty(), VnTime.formatDateTime(s.createdAt)),
            enabled = !state.submitting,
            modifier = Modifier.testTag("recon_suggestion_${s.id}")
        )
    }
}

@Composable
private fun CategoryPicker(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    PickerTitle(R.string.m10_rec_categories_title)
    when {
        state.categoriesLoading -> Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.padding(PosSpacing.xs))
            Text(stringResource(R.string.m10_rec_categories_loading), style = MaterialTheme.typography.bodyMedium)
        }
        state.categoriesError -> Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(stringResource(R.string.m10_rec_categories_error), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            RetryButton(stringResource(R.string.m10_rec_retry), { onEvent(ReconDetailUiEvent.OnRetryCategories) })
        }
        state.categories.isEmpty() -> Text(stringResource(R.string.m10_rec_categories_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> state.categories.forEach { c ->
            SheetOptionRow(
                text = c.name,
                selected = state.categoryId == c.id,
                onClick = { onEvent(ReconDetailUiEvent.OnPickCategory(c.id)) },
                enabled = !state.submitting,
                modifier = Modifier.testTag("recon_category_${c.id}")
            )
        }
    }
}

@Composable
private fun ReasonPicker(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    PickerTitle(R.string.m10_rec_reasons_title)
    NonRevenueReason.entries.forEach { r ->
        SheetOptionRow(
            text = stringResource(reasonLabelRes(r)),
            selected = state.reason == r,
            onClick = { onEvent(ReconDetailUiEvent.OnPickReason(r)) },
            enabled = !state.submitting,
            modifier = Modifier.testTag("recon_reason_${r.code}")
        )
    }
}

@Composable
private fun PickerTitle(titleRes: Int) {
    Text(stringResource(titleRes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private const val DISABLED_ALPHA = 0.38f

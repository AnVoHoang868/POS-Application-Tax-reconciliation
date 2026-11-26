package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.ui.common.AppBottomSheet
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.feature.reconciliation.actionLabelRes
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconInlineError
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.components.ActionChooser
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.components.AmountComparisonCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.components.DetailHeader
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.components.HistoryCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.components.PaymentCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.components.ResolveForm
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Detail of one bank line as a bottom sheet. Closing and reloading the lists is left to the caller. */
@Composable
fun ReconDetailSheet(
    id: String,
    isOnline: Boolean,
    onDismiss: () -> Unit,
    onResolved: () -> Unit,
    onStale: () -> Unit,
    viewModel: ReconDetailViewModel = hiltViewModel(key = "recon_detail")
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Open once per show: a rotation recreates the sheet but must keep the half-filled form.
    var openedFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        if (openedFor != id) {
            openedFor = id
            viewModel.onEvent(ReconDetailUiEvent.OnOpen(id))
        }
    }
    LaunchedEffect(isOnline) { viewModel.onEvent(ReconDetailUiEvent.OnConnectivityChanged(isOnline)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                ReconDetailUiEffect.Resolved -> onResolved()
                ReconDetailUiEffect.Stale -> onStale()
            }
        }
    }
    // The ViewModel is reused between lines: until OnOpen runs, show the loading state, never the previous line.
    val state = if (uiState.id == id) uiState else ReconDetailUiState(id = id, isLoading = true, isOnline = isOnline)
    ReconDetailSheetContent(state, viewModel::onEvent, onDismiss)
}

@Composable
fun ReconDetailSheetContent(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit, onDismiss: () -> Unit) {
    AppBottomSheet(
        title = stringResource(R.string.m10_rec_detail_title),
        onDismiss = { if (!state.submitting) onDismiss() },
        footer = if (state.action != null) ({ FormFooter(state, onEvent) }) else null
    ) {
        val detail = state.detail
        when {
            detail != null -> DetailBody(detail, state, onEvent)
            state.loadError != null -> ReconInlineError(state.loadError, onRetry = { onEvent(ReconDetailUiEvent.OnRetry) }, modifier = Modifier.testTag("recon_detail_error"))
            else -> Box(Modifier.fillMaxWidth().padding(PosSpacing.xl).testTag("recon_detail_loading"), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
    if (state.showConfirm) ConfirmDialog(state, onEvent)
}

@Composable
private fun DetailBody(detail: ReconDetail, state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    val rec = detail.transaction.reconciliation
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.padding(bottom = PosSpacing.s)) {
        DetailHeader(detail)
        if (rec != null) AmountComparisonCard(rec)
        PaymentCard(detail.payment)
        if (rec != null && rec.status == ProcessingStatus.RESOLVED) HistoryCard(rec)
        if (rec?.status == ProcessingStatus.UNHANDLED) {
            if (state.action == null) {
                if (detail.allowedActions.isEmpty()) {
                    Text(stringResource(R.string.m10_rec_detail_no_actions), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ActionChooser(detail.allowedActions, enabled = state.canWrite, onSelect = { onEvent(ReconDetailUiEvent.OnSelectAction(it)) })
                }
            } else {
                ResolveForm(state, onEvent)
            }
        }
        state.submitError?.let {
            Text(stringResource(resolveErrorRes(it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("recon_submit_error"))
        }
    }
}

/** Submit button (disabled until the form is valid, spinner while sending) and Back. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.FormFooter(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    AppPrimaryButton(
        text = stringResource(R.string.m10_rec_submit),
        onClick = { onEvent(ReconDetailUiEvent.OnSubmit) },
        enabled = state.canSubmit,
        loading = state.submitting,
        legibleDisabled = true,
        modifier = Modifier.testTag("recon_submit")
    )
    AppOutlinedButton(
        text = stringResource(R.string.m10_rec_detail_back),
        onClick = { onEvent(ReconDetailUiEvent.OnSelectAction(null)) },
        enabled = !state.submitting,
        modifier = Modifier.testTag("recon_form_back")
    )
}

@Composable
private fun ConfirmDialog(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    val action = state.action ?: return
    val amount = state.detail?.transaction?.amount ?: return
    AppDialog(
        title = stringResource(R.string.m10_rec_confirm_title),
        onDismiss = { onEvent(ReconDetailUiEvent.OnDismissConfirm) },
        confirmLabel = stringResource(R.string.m10_rec_confirm_ok),
        onConfirm = { onEvent(ReconDetailUiEvent.OnConfirm) },
        dismissLabel = stringResource(R.string.m10_rec_confirm_cancel),
        loading = state.submitting,
        confirmEnabled = state.canSubmit
    ) {
        DialogMessage(stringResource(R.string.m10_rec_confirm_message, stringResource(actionLabelRes(action)), MoneyInput.format(amount)))
        DialogMessage(stringResource(R.string.m10_rec_confirm_note, state.note.trim()))
    }
}

private fun resolveErrorRes(error: ResolveError): Int = when (error) {
    ResolveError.AlreadyResolved -> R.string.m10_rec_resolve_error_already
    ResolveError.NotAllowed -> R.string.m10_rec_resolve_error_not_allowed
    ResolveError.Invalid -> R.string.m10_rec_resolve_error_invalid
    ResolveError.Network -> R.string.m10_rec_resolve_error_network
    ResolveError.Timeout -> R.string.m10_rec_resolve_error_timeout
    ResolveError.Generic -> R.string.m10_rec_resolve_error_generic
}

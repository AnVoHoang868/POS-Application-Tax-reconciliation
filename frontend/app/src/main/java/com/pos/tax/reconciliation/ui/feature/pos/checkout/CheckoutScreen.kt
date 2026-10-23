package com.pos.tax.reconciliation.ui.feature.pos.checkout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.checkout.components.PaymentDraftCard

/** Màn thanh toán: chia đủ 100% số phải trả, chốt đơn một lần (idempotent theo mã hóa đơn). */
@Composable
fun CheckoutScreen(
    onBack: () -> Unit,
    onInvoiceCreated: (invoiceId: String) -> Unit,
    viewModel: CheckoutViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val isOnline by rememberIsOnline()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is CheckoutUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
                is CheckoutUiEffect.ShowMessageRes -> snackbarHostState.showSnackbar(context.getString(effect.resId))
                is CheckoutUiEffect.OpenInvoice -> onInvoiceCreated(effect.invoiceId)
                CheckoutUiEffect.Close -> onBack()
            }
        }
    }
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { snackbarHostState.showSnackbar(it) }
    }

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.pos_payment_modal_title),
                    onBack = { if (!uiState.isSubmitting) onBack() }
                )
            }
        },
        bottomBar = {
            AppBottomActionBar {
                if (!isOnline) {
                    Text(
                        stringResource(R.string.pos_offline_block),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                AppPrimaryButton(
                    text = stringResource(
                        if (uiState.willBePending) R.string.pos_checkout_create_pending else R.string.pos_btn_complete_checkout
                    ),
                    onClick = { viewModel.onEvent(CheckoutUiEvent.OnSubmit) },
                    enabled = uiState.canSubmit && isOnline,
                    loading = uiState.isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoadingOptions && uiState.options.isEmpty() -> LoadingState()
                uiState.optionsError != null && uiState.options.isEmpty() -> ErrorState(
                    message = uiState.optionsError.orEmpty(),
                    retryLabel = stringResource(R.string.pos_retry),
                    onRetry = { viewModel.onEvent(CheckoutUiEvent.OnRetryOptions) }
                )
                else -> CheckoutBody(uiState, viewModel::onEvent)
            }
        }
    }
}

@Composable
private fun CheckoutBody(state: CheckoutUiState, onEvent: (CheckoutUiEvent) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        PayableHeader(state)
        state.drafts.forEach { draft ->
            PaymentDraftCard(
                draft = draft,
                methods = state.availableMethods,
                accounts = state.accountsFor(draft.method),
                canRemove = state.drafts.size > 1,
                onMethodChange = { onEvent(CheckoutUiEvent.OnMethodChanged(draft.id, it)) },
                onAccountChange = { onEvent(CheckoutUiEvent.OnAccountChanged(draft.id, it)) },
                onAmountChange = { onEvent(CheckoutUiEvent.OnAmountChanged(draft.id, it)) },
                onFillRemaining = { onEvent(CheckoutUiEvent.OnFillRemaining(draft.id)) },
                onTenderedChange = { onEvent(CheckoutUiEvent.OnTenderedChanged(draft.id, it)) },
                onRemove = { onEvent(CheckoutUiEvent.OnRemovePayment(draft.id)) }
            )
        }
        OutlinedButton(onClick = { onEvent(CheckoutUiEvent.OnAddPayment) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null)
            Text(stringResource(R.string.pos_payment_add), modifier = Modifier.padding(start = 8.dp))
        }
        if (state.willBePending) {
            Text(
                text = stringResource(R.string.pos_checkout_pending_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppTextField(
            value = state.note,
            onValueChange = { onEvent(CheckoutUiEvent.OnNoteChanged(it)) },
            label = stringResource(R.string.pos_checkout_note),
            singleLine = false,
            maxLength = 1000
        )
    }
}

@Composable
private fun PayableHeader(state: CheckoutUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.pos_summary_payable), style = MaterialTheme.typography.labelLarge)
        Text(
            CurrencyFormatter.formatVnd(state.payable),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = stringResource(R.string.pos_summary_estimate_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val remaining = state.remaining
        if (remaining != 0L) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    stringResource(if (remaining > 0) R.string.pos_payment_remaining else R.string.pos_payment_excess),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    CurrencyFormatter.formatVnd(kotlin.math.abs(remaining)),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

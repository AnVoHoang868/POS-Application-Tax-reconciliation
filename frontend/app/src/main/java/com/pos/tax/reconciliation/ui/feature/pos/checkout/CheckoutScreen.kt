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
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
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
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.SwitchRow
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.checkout.components.PaymentDraftCard

/** Số khoản thanh toán tối đa trên một hóa đơn (khớp giới hạn của máy chủ). */
private const val MAX_PAYMENTS = 10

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
        if (state.availableMethods.isEmpty()) {
            EmptyState(
                icon = Icons.Default.AccountBalanceWallet,
                title = stringResource(R.string.pos_payment_no_methods_title),
                message = stringResource(R.string.pos_payment_no_methods_message),
                actionLabel = stringResource(R.string.pos_retry),
                onAction = { onEvent(CheckoutUiEvent.OnRetryOptions) },
                modifier = Modifier.fillMaxWidth()
            )
            return@Column
        }
        state.drafts.forEach { draft ->
            // Chỉ gợi ý "Điền nốt" khi số đó khác số đang nhập và còn dương.
            val fill = (state.payable - state.drafts.filter { it.id != draft.id }.sumOf { it.amount }).coerceAtLeast(0L)
            PaymentDraftCard(
                draft = draft,
                methods = state.availableMethods,
                accounts = state.accountsFor(draft.method),
                canRemove = state.drafts.size > 1,
                onMethodChange = { onEvent(CheckoutUiEvent.OnMethodChanged(draft.id, it)) },
                onAccountChange = { onEvent(CheckoutUiEvent.OnAccountChanged(draft.id, it)) },
                onAmountChange = { onEvent(CheckoutUiEvent.OnAmountChanged(draft.id, it)) },
                fillAmount = fill.takeIf { it > 0L && it != draft.amount },
                onFillRemaining = { onEvent(CheckoutUiEvent.OnFillRemaining(draft.id)) },
                onTenderedChange = { onEvent(CheckoutUiEvent.OnTenderedChanged(draft.id, it)) },
                onRemove = { onEvent(CheckoutUiEvent.OnRemovePayment(draft.id)) }
            )
        }
        // Chỉ khi còn phần chưa có khoản nào trả: chia thêm một hình thức cho phần còn lại.
        if (state.remaining > 0L && state.drafts.isNotEmpty() && state.drafts.size < MAX_PAYMENTS) {
            TextButton(onClick = { onEvent(CheckoutUiEvent.OnAddPayment) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, null)
                Text(
                    text = stringResource(R.string.pos_payment_add_remaining, CurrencyFormatter.formatVnd(state.remaining)),
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
        if (state.willBePending) {
            Text(
                text = stringResource(R.string.pos_checkout_pending_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        BuyerSection(state, onEvent)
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

/** Switch "Xuất hóa đơn điện tử": off = retail e-invoice ("Khách lẻ"); on = tax code, name, address, email. */
@Composable
private fun BuyerSection(state: CheckoutUiState, onEvent: (CheckoutUiEvent) -> Unit) {
    SwitchRow(
        title = stringResource(R.string.pos_buyer_toggle),
        supporting = null,
        checked = state.buyerEnabled,
        onCheckedChange = { onEvent(CheckoutUiEvent.OnBuyerToggled(it)) },
        leadingIcon = Icons.Default.Business
    )
    if (!state.buyerEnabled) return
    AppTextField(
        value = state.buyerTaxCode,
        onValueChange = { onEvent(CheckoutUiEvent.OnBuyerTaxCodeChanged(it)) },
        label = stringResource(R.string.pos_buyer_tax_code),
        error = if (state.buyerTaxCodeInvalid) stringResource(R.string.pos_buyer_tax_code_invalid) else null,
        keyboardType = KeyboardType.Number,
        maxLength = 14
    )
    AppTextField(
        value = state.buyerName,
        onValueChange = { onEvent(CheckoutUiEvent.OnBuyerNameChanged(it)) },
        label = stringResource(R.string.pos_buyer_name),
        capitalization = KeyboardCapitalization.Words,
        maxLength = 255
    )
    AppTextField(
        value = state.buyerAddress,
        onValueChange = { onEvent(CheckoutUiEvent.OnBuyerAddressChanged(it)) },
        label = stringResource(R.string.pos_buyer_address),
        helper = stringResource(R.string.m1_field_optional),
        maxLength = 500
    )
    AppTextField(
        value = state.buyerEmail,
        onValueChange = { onEvent(CheckoutUiEvent.OnBuyerEmailChanged(it)) },
        label = stringResource(R.string.pos_buyer_email),
        helper = stringResource(R.string.m1_field_optional),
        error = if (state.buyerEmailInvalid) stringResource(R.string.pos_buyer_email_invalid) else null,
        keyboardType = KeyboardType.Email,
        maxLength = 255
    )
}

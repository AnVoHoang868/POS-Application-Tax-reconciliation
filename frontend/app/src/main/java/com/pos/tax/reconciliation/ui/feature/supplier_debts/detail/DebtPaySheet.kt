package com.pos.tax.reconciliation.ui.feature.supplier_debts.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayAccount
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/** Bảng trả nợ một đợt: số tiền (có "Trả hết"), tài khoản chi và ghi chú. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DebtPaySheet(
    state: PayState,
    debt: SupplierDebt,
    onEvent: (SupplierDebtDetailUiEvent) -> Unit
) {
    val remain = debt.remainAmount
    val focusRequester = remember { FocusRequester() }
    // Mở bảng là đặt con trỏ vào ô số tiền (UIRule 3.1).
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    ModalBottomSheet(
        onDismissRequest = { onEvent(SupplierDebtDetailUiEvent.OnPayDismiss) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.m7_pay_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.m7_pay_remaining, CurrencyFormatter.formatVnd(remain)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Vượt số còn nợ báo ngay khi gõ; "chưa nhập" chỉ báo sau khi bấm xác nhận.
            val amountError = when {
                state.amount > remain -> stringResource(R.string.m7_err_amount_exceeds, CurrencyFormatter.formatVnd(remain))
                state.error == PayError.AmountRequired -> stringResource(R.string.m7_err_amount_required)
                else -> null
            }
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(
                    value = state.amountText,
                    onValueChange = { onEvent(SupplierDebtDetailUiEvent.OnAmountChanged(it)) },
                    label = stringResource(R.string.m7_pay_amount),
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                    placeholder = stringResource(R.string.m7_pay_amount_hint),
                    keyboardType = KeyboardType.Number,
                    maxLength = MAX_AMOUNT_LENGTH,
                    error = amountError,
                    enabled = !state.isSubmitting,
                    thousandsSeparator = true,
                    suffixText = stringResource(R.string.m7_pay_amount_suffix)
                )
                TextButton(
                    onClick = { onEvent(SupplierDebtDetailUiEvent.OnFillAll) },
                    enabled = !state.isSubmitting,
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text(stringResource(R.string.m7_pay_fill_all)) }
            }

            Text(
                stringResource(R.string.m7_pay_account),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            when {
                state.isLoadingAccounts -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                state.accountsError != null -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.accountsError, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { onEvent(SupplierDebtDetailUiEvent.OnReloadAccounts) }) {
                        Text(stringResource(R.string.m7_pay_accounts_retry))
                    }
                }
                state.accounts.isEmpty() -> Text(
                    stringResource(R.string.m7_pay_accounts_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.accounts.forEach { account ->
                        AccountOption(
                            account = account,
                            selected = account.id == state.accountId,
                            enabled = !state.isSubmitting,
                            onClick = { onEvent(SupplierDebtDetailUiEvent.OnAccountSelected(account.id)) }
                        )
                    }
                }
            }
            if (state.error == PayError.AccountRequired) {
                Text(stringResource(R.string.m7_err_account_required), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            AppTextField(
                value = state.note,
                onValueChange = { onEvent(SupplierDebtDetailUiEvent.OnNoteChanged(it)) },
                label = stringResource(R.string.m7_pay_note),
                enabled = !state.isSubmitting,
                placeholder = stringResource(R.string.m7_pay_note_hint),
                maxLength = MAX_NOTE_LENGTH,
                imeAction = ImeAction.Done,
                singleLine = false
            )

            (state.error as? PayError.Server)?.let {
                Text(it.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }

            AppPrimaryButton(
                text = if (state.amount > 0L) stringResource(R.string.m7_pay_submit, CurrencyFormatter.formatVnd(state.amount))
                else stringResource(R.string.m7_pay_submit_empty),
                onClick = { onEvent(SupplierDebtDetailUiEvent.OnPaySubmit) },
                enabled = state.canSubmit(remain),
                loading = state.isSubmitting,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
        }
    }

    if (state.confirming) {
        AppDialog(
            title = stringResource(R.string.m7_confirm_title),
            icon = Icons.Default.AccountBalanceWallet,
            centered = true,
            onDismiss = { onEvent(SupplierDebtDetailUiEvent.OnPayConfirmDismiss) },
            confirmLabel = stringResource(R.string.m7_confirm_ok),
            dismissLabel = stringResource(R.string.m7_confirm_cancel),
            onConfirm = { onEvent(SupplierDebtDetailUiEvent.OnPayConfirm) }
        ) {
            DialogMessage(
                text = stringResource(
                    R.string.m7_confirm_message,
                    CurrencyFormatter.formatVnd(state.amount),
                    debt.supplier.name,
                    state.selectedAccount()?.name.orEmpty()
                ),
                centered = true
            )
        }
    }
}

private const val MAX_AMOUNT_LENGTH = 13
private const val MAX_NOTE_LENGTH = 1000

@Composable
private fun AccountOption(account: DebtPayAccount, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.padding(8.dp))
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                account.bankName?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

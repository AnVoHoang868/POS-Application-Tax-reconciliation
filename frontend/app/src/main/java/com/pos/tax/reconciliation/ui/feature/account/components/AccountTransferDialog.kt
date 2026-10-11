package com.pos.tax.reconciliation.ui.feature.account.components

import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.account.AccountUiEvent
import com.pos.tax.reconciliation.ui.feature.account.AccountUiState

/** Chuyển quỹ giữa hai tài khoản của cửa hàng (cần cờ cashbook.write). */
@Composable
fun AccountTransferDialog(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit
) {
    if (!uiState.showTransferDialog) return
    val from = uiState.transferFrom ?: return
    val busy = uiState.isSubmittingTransfer

    AlertDialog(
        onDismissRequest = { if (!busy) onEvent(AccountUiEvent.OnDismissTransferDialog) },
        title = {
            Text(
                text = stringResource(R.string.m1_acc_transfer_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(Modifier.fillMaxWidth().clearFocusOnTapOutside(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.m1_acc_transfer_from, from.name),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(
                        R.string.m1_acc_transfer_balance,
                        CurrencyFormatter.formatVnd(from.currentBalance)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = stringResource(R.string.m1_acc_transfer_to_label),
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.transferTargets.forEach { target ->
                        FilterChip(
                            selected = uiState.transferToId == target.id,
                            onClick = { onEvent(AccountUiEvent.OnTransferToSelected(target.id)) },
                            label = { Text(target.name) },
                            enabled = !busy
                        )
                    }
                }
                uiState.transferToError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                OutlinedTextField(
                    value = uiState.transferAmountInput,
                    onValueChange = { input ->
                        onEvent(AccountUiEvent.OnTransferAmountChanged(input.filter { it.isDigit() }.take(15)))
                    },
                    label = { Text(stringResource(R.string.m1_acc_transfer_amount_label)) },
                    visualTransformation = CurrencyAmountVisualTransformation(),
                    isError = uiState.transferAmountError != null,
                    supportingText = uiState.transferAmountError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = uiState.transferNoteInput,
                    onValueChange = { onEvent(AccountUiEvent.OnTransferNoteChanged(it.take(500))) },
                    label = { Text(stringResource(R.string.m1_acc_transfer_note_label)) },
                    maxLines = 2,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onEvent(AccountUiEvent.OnSubmitTransfer) },
                enabled = !busy && uiState.transferAmountInput.isNotBlank()
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.m1_acc_transfer_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(AccountUiEvent.OnDismissTransferDialog) }, enabled = !busy) {
                Text(stringResource(R.string.account_btn_cancel))
            }
        }
    )
}

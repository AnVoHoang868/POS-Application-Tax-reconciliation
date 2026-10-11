package com.pos.tax.reconciliation.ui.feature.account.components

import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShortText
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.account.AccountUiEvent
import com.pos.tax.reconciliation.ui.feature.account.AccountUiState
import com.pos.tax.reconciliation.ui.theme.SemanticError
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess

@Composable
fun AccountAdjustDialog(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit
) {
    if (!uiState.showAdjustDialog) return

    val account = uiState.adjustingAccount ?: return
    val currentBalance = account.currentBalance

    // Compute live difference
    val actualBalance = uiState.adjustBalanceInput.trim().toLongOrNull()
    val diff = actualBalance?.let { it - currentBalance }

    AlertDialog(
        onDismissRequest = {
            if (!uiState.isSubmittingAdjust) {
                onEvent(AccountUiEvent.OnDismissAdjustDialog)
            }
        },
        title = {
            Text(
                text = stringResource(id = R.string.account_dialog_title_adjust),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().clearFocusOnTapOutside(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Account summary badge
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = stringResource(id = R.string.account_adjust_target_label, account.name),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                id = R.string.account_adjust_current_balance_label,
                                CurrencyFormatter.formatVnd(currentBalance)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Actual Balance Input with Live Currency Formatting
                OutlinedTextField(
                    value = uiState.adjustBalanceInput,
                    onValueChange = { input ->
                        val digits = input.filter { it.isDigit() }
                        onEvent(AccountUiEvent.OnAdjustBalanceChanged(digits))
                    },
                    label = { Text(stringResource(id = R.string.account_adjust_actual_balance_label)) },
                    leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null) },
                    visualTransformation = CurrencyAmountVisualTransformation(),
                    isError = uiState.adjustBalanceError != null,
                    supportingText = uiState.adjustBalanceError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !uiState.isSubmittingAdjust,
                    modifier = Modifier.fillMaxWidth()
                )

                // Live difference preview
                if (diff != null) {
                    val diffColor = when {
                        diff > 0L -> SemanticSuccess
                        diff < 0L -> SemanticError
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(diffColor.copy(alpha = 0.1f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(id = R.string.account_adjust_diff_label, ""),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = CurrencyFormatter.formatDiffVnd(diff),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = diffColor
                            )
                        }
                    }
                }

                // Reason input
                OutlinedTextField(
                    value = uiState.adjustReasonInput,
                    onValueChange = { onEvent(AccountUiEvent.OnAdjustReasonChanged(it)) },
                    label = { Text(stringResource(id = R.string.account_adjust_reason_label)) },
                    placeholder = { Text(stringResource(id = R.string.account_adjust_reason_placeholder)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ShortText, contentDescription = null) },
                    isError = uiState.adjustReasonError != null,
                    supportingText = uiState.adjustReasonError?.let { { Text(it) } },
                    singleLine = false,
                    maxLines = 2,
                    enabled = !uiState.isSubmittingAdjust,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onEvent(AccountUiEvent.OnSubmitAdjust) },
                enabled = !uiState.isSubmittingAdjust &&
                        uiState.adjustBalanceInput.isNotBlank() &&
                        uiState.adjustReasonInput.isNotBlank()
            ) {
                if (uiState.isSubmittingAdjust) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(id = R.string.account_btn_confirm_adjust))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onEvent(AccountUiEvent.OnDismissAdjustDialog) },
                enabled = !uiState.isSubmittingAdjust
            ) {
                Text(stringResource(id = R.string.account_btn_cancel))
            }
        }
    )
}

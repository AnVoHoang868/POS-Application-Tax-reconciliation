package com.pos.tax.reconciliation.ui.feature.account.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.account.AccountUiEvent
import com.pos.tax.reconciliation.ui.feature.account.AccountUiState

@Composable
fun AccountCloseConfirmDialog(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit
) {
    if (!uiState.showCloseConfirmDialog) return

    val account = uiState.closingAccount ?: return

    AlertDialog(
        onDismissRequest = {
            if (!uiState.isClosing) {
                onEvent(AccountUiEvent.OnDismissCloseConfirmDialog)
            }
        },
        title = {
            Text(
                text = stringResource(id = R.string.account_dialog_title_close),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = stringResource(id = R.string.account_dialog_close_msg, account.name),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = { onEvent(AccountUiEvent.OnConfirmCloseAccount) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                enabled = !uiState.isClosing
            ) {
                if (uiState.isClosing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(id = R.string.account_btn_confirm_close))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onEvent(AccountUiEvent.OnDismissCloseConfirmDialog) },
                enabled = !uiState.isClosing
            ) {
                Text(stringResource(id = R.string.account_btn_cancel))
            }
        }
    )
}

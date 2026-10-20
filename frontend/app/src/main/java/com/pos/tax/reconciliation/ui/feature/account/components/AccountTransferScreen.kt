package com.pos.tax.reconciliation.ui.feature.account.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.account.AccountUiEvent
import com.pos.tax.reconciliation.ui.feature.account.AccountUiState

/** Màn chuyển quỹ (toàn màn hình): thẻ tài khoản nguồn, chọn đích, số tiền, ghi chú. */
@Composable
fun AccountTransferScreen(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val from = uiState.transferFrom ?: return
    val busy = uiState.isSubmittingTransfer

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m1_acc_transfer_title),
                    onBack = { if (!busy) onEvent(AccountUiEvent.OnDismissTransferDialog) }
                )
            }
        },
        bottomBar = {
            AppBottomActionBar {
                AppPrimaryButton(
                    text = stringResource(R.string.m1_acc_transfer_confirm),
                    onClick = { onEvent(AccountUiEvent.OnSubmitTransfer) },
                    enabled = !busy && uiState.transferAmountInput.isNotBlank(),
                    loading = busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionLabel(stringResource(R.string.acc_ui_transfer_from))
            FromCard(from)

            SectionLabel(stringResource(R.string.acc_ui_transfer_to))
            if (uiState.transferTargets.isEmpty()) {
                Text(
                    stringResource(R.string.acc_ui_transfer_no_target),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                uiState.transferTargets.forEach { target ->
                    TargetRow(
                        account = target,
                        selected = uiState.transferToId == target.id,
                        enabled = !busy,
                        onClick = { onEvent(AccountUiEvent.OnTransferToSelected(target.id)) }
                    )
                }
            }
            uiState.transferToError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            FormCard {
                AppTextField(
                    value = uiState.transferAmountInput,
                    onValueChange = { onEvent(AccountUiEvent.OnTransferAmountChanged(it.filter(Char::isDigit).take(15))) },
                    label = stringResource(R.string.m1_acc_transfer_amount_label),
                    maxLength = 15,
                    error = uiState.transferAmountError,
                    enabled = !busy,
                    keyboardType = KeyboardType.Number,
                    thousandsSeparator = true,
                    suffixText = "đ",
                    modifier = Modifier.fillMaxWidth()
                )
                AppTextField(
                    value = uiState.transferNoteInput,
                    onValueChange = { onEvent(AccountUiEvent.OnTransferNoteChanged(it.take(500))) },
                    label = stringResource(R.string.m1_acc_transfer_note_label),
                    maxLength = 500,
                    enabled = !busy,
                    imeAction = ImeAction.Done,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun FromCard(from: Account) {
    val style = accountTypeStyle(from.accountType)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = style.container,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) { Icon(style.icon, null, tint = style.tint, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(from.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = stringResource(R.string.acc_ui_transfer_available) + ": " + CurrencyFormatter.formatVnd(from.currentBalance),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TargetRow(account: Account, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val style = accountTypeStyle(account.accountType)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(style.container),
                contentAlignment = Alignment.Center
            ) { Icon(style.icon, null, tint = style.tint, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    CurrencyFormatter.formatVnd(account.currentBalance),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Spacer(Modifier.width(8.dp))
        }
    }
}

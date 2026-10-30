package com.pos.tax.reconciliation.ui.feature.cashbook.form.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.ChoiceCard
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseFormUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseFormUiState
import com.pos.tax.reconciliation.ui.theme.PosRadius

/** Số tài khoản tối đa để hiện dạng thẻ nhỏ; nhiều hơn thì dùng ô chọn mở bảng đáy như cũ. */
internal const val ACCOUNT_CARD_LIMIT = 4

private fun accountIcon(type: AccountType) = when (type) {
    AccountType.CASH -> Icons.Default.Payments
    AccountType.BANK -> Icons.Default.AccountBalance
    AccountType.E_WALLET -> Icons.Default.AccountBalanceWallet
}

/**
 * Chọn tài khoản: <= 4 tài khoản hoạt động thì lưới 2 cột thẻ nhỏ (tile theo loại, tên, loại; KHÔNG số dư), thẻ chọn có
 * viền primary và dấu tick; nhiều hơn thì một ô chọn mở bảng đáy.
 */
@Composable
internal fun AccountPicker(uiState: ExpenseFormUiState, enabled: Boolean, onEvent: (ExpenseFormUiEvent) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val error = uiState.accountError?.let { stringResource(it) }
    if (uiState.accounts.size > ACCOUNT_CARD_LIMIT) {
        ChoiceCard(
            label = stringResource(R.string.m9_form_account_label),
            value = uiState.account?.name,
            supporting = uiState.account?.let { accountTypeLabel(it.accountType) },
            placeholder = stringResource(R.string.m9_form_account_placeholder),
            onClick = { onEvent(ExpenseFormUiEvent.OnOpenAccountSheet) },
            leading = {
                val type = uiState.account?.accountType ?: AccountType.CASH
                AppIconTile(accountIcon(type), scheme.surfaceContainerHigh, scheme.onSurfaceVariant, size = 36.dp)
            },
            error = error,
            highlightError = uiState.accountHighlight,
            enabled = enabled && uiState.accountsState == com.pos.tax.reconciliation.ui.feature.cashbook.LoadState.Loaded
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.m9_form_account_label),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        uiState.accounts.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { account ->
                    AccountCard(
                        account = account,
                        selected = uiState.account?.id == account.id,
                        error = error != null || uiState.accountHighlight,
                        enabled = enabled,
                        onClick = { onEvent(ExpenseFormUiEvent.OnAccountSelected(account.id)) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        if (error != null) {
            Text(error, style = MaterialTheme.typography.labelLarge, color = scheme.error, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

@Composable
private fun AccountCard(
    account: CashbookAccountOption,
    selected: Boolean,
    error: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val border = when {
        selected -> BorderStroke(2.dp, scheme.primary)
        error -> BorderStroke(2.dp, scheme.error)
        else -> BorderStroke(1.dp, scheme.outlineVariant)
    }
    Surface(
        shape = RoundedCornerShape(PosRadius.field),
        color = if (selected) scheme.primaryContainer.copy(alpha = 0.4f) else scheme.surfaceContainerLow,
        border = border,
        modifier = modifier.heightIn(min = 56.dp).selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppIconTile(accountIcon(account.accountType), scheme.surfaceContainerHigh, scheme.onSurfaceVariant, size = 32.dp)
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text(accountTypeLabel(account.accountType), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
            }
            if (selected) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(20.dp))
        }
    }
}

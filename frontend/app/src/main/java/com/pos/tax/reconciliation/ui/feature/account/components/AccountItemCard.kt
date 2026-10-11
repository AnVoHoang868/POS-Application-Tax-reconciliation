package com.pos.tax.reconciliation.ui.feature.account.components

import com.pos.tax.reconciliation.ui.common.AppDropdownMenu
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.ui.theme.SemanticError

@Composable
fun AccountItemCard(
    account: Account,
    canManage: Boolean,
    canTransfer: Boolean,
    isBalanceHidden: Boolean,
    onOpen: (Account) -> Unit,
    onTransfer: (Account) -> Unit,
    onEdit: (Account) -> Unit,
    onAdjust: (Account) -> Unit,
    onClose: (Account) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpen(account) }
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(16.dp)
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon representing account type
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        when (account.accountType) {
                            AccountType.CASH -> MaterialTheme.colorScheme.primaryContainer
                            AccountType.BANK -> MaterialTheme.colorScheme.secondaryContainer
                            AccountType.E_WALLET -> MaterialTheme.colorScheme.tertiaryContainer
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (account.accountType) {
                        AccountType.CASH -> Icons.Default.Payments
                        AccountType.BANK -> Icons.Default.AccountBalance
                        AccountType.E_WALLET -> Icons.Default.AccountBalanceWallet
                    },
                    contentDescription = null,
                    tint = when (account.accountType) {
                        AccountType.CASH -> MaterialTheme.colorScheme.primary
                        AccountType.BANK -> MaterialTheme.colorScheme.secondary
                        AccountType.E_WALLET -> MaterialTheme.colorScheme.tertiary
                    },
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Main Info
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = account.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (account.isDefault) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(id = R.string.account_badge_default),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Detail text with masked account number
                val accNumber = account.accountNumber
                val maskedAccNumber = CurrencyFormatter.maskAccountNumber(accNumber)
                val bank = account.bankName

                val subtitleText = when {
                    !maskedAccNumber.isBlank() && !bank.isNullOrBlank() ->
                        "$bank • $maskedAccNumber"
                    !maskedAccNumber.isBlank() ->
                        stringResource(id = R.string.account_number_label, maskedAccNumber)
                    else ->
                        when (account.accountType) {
                            AccountType.CASH -> stringResource(id = R.string.account_summary_cash)
                            AccountType.BANK -> stringResource(id = R.string.account_summary_bank)
                            AccountType.E_WALLET -> stringResource(id = R.string.account_summary_wallet)
                        }
                }

                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Balance with privacy support
                Text(
                    text = CurrencyFormatter.formatMasked(account.currentBalance, isBalanceHidden),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (account.currentBalance < 0L && !isBalanceHidden) SemanticError
                    else MaterialTheme.colorScheme.primary
                )
            }

            // Menu thao tác theo cờ quyền
            if (canManage || canTransfer) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AppDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        if (canTransfer) {
                            DropdownMenuItem(
                                text = { Text(stringResource(id = R.string.m1_acc_action_transfer)) },
                                leadingIcon = {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onTransfer(account)
                                }
                            )
                        }

                        if (canManage) {
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.account_action_edit)) },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onEdit(account)
                            }
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.account_action_adjust)) },
                            leadingIcon = {
                                Icon(Icons.Default.Tune, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onAdjust(account)
                            }
                        )

                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(id = R.string.account_action_close),
                                    color = SemanticError
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = SemanticError
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onClose(account)
                            }
                        )
                        }
                    }
                }
            }
        }
    }
}

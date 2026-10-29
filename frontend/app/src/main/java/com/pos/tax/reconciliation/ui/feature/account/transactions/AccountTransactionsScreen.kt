package com.pos.tax.reconciliation.ui.feature.account.transactions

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.account.components.txnStyle
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.OnBrandMuted
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun AccountTransactionsScreen(
    viewModel: AccountTransactionsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AccountTransactionsContent(state, viewModel::onEvent, onNavigateBack)
}

@Composable
private fun AccountTransactionsContent(
    state: AccountTransactionsUiState,
    onEvent: (AccountTransactionsUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val subtitle = buildList {
        state.accountType?.let { add(accountTypeLabel(it)) }
        CurrencyFormatter.maskAccountNumber(state.accountNumber).takeIf { it.isNotBlank() }?.let { add(it) }
    }.joinToString(" · ").ifBlank { null }

    AppScreenScaffold(
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = state.accountName.ifBlank { stringResource(R.string.m1_acc_hist_title) },
                    subtitle = subtitle,
                    onBack = onNavigateBack,
                    bottomPadding = if (state.currentBalance != null) 4.dp else 16.dp
                )
                state.currentBalance?.let { bal ->
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            stringResource(R.string.acc_ui_ledger_balance_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = OnBrandMuted
                        )
                        Text(
                            CurrencyFormatter.formatVnd(bal),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = AppWhite
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.noPermission -> EmptyState(
                    icon = Icons.Default.ReceiptLong,
                    title = stringResource(R.string.m9_no_permission_title),
                    message = stringResource(R.string.m9_no_permission_message)
                )

                state.isLoading && state.items.isEmpty() ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))

                state.errorMessage != null && state.items.isEmpty() ->
                    Column(
                        Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(state.errorMessage, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                        OutlinedButton(onClick = { onEvent(AccountTransactionsUiEvent.OnRefresh) }) {
                            Text(stringResource(R.string.m1_retry))
                        }
                    }

                state.items.isEmpty() -> EmptyState(
                    icon = Icons.Default.ReceiptLong,
                    title = stringResource(R.string.m1_acc_hist_empty)
                )

                else -> {
                    val today = remember { dateKey(0) }
                    val yesterday = remember { dateKey(-1) }
                    val groups = remember(state.items) { state.items.groupBy { it.occurredAt.take(10) }.toList() }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 16.dp, bottom = 24.dp)
                    ) {
                        groups.forEach { (day, rows) ->
                            item(key = "h_$day") {
                                Text(
                                    text = when (day) {
                                        today -> stringResource(R.string.acc_ui_ledger_today)
                                        yesterday -> stringResource(R.string.acc_ui_ledger_yesterday)
                                        else -> displayDate(day)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                )
                            }
                            items(rows, key = { it.id }) { TransactionRow(it) }
                        }
                        item(key = "footer") {
                            if (state.isLoadingMore) {
                                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                }
                            } else if (state.nextCursor != null) {
                                OutlinedButton(
                                    onClick = { onEvent(AccountTransactionsUiEvent.OnLoadMore) },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(stringResource(R.string.m1_acc_hist_load_more)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(txn: AccountTransaction) {
    val style = txnStyle(txn.txnType, txn.signedAmount, txn.refType)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(style.container),
                contentAlignment = Alignment.Center
            ) { Icon(style.icon, null, tint = style.tint, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(style.labelRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val time = txn.occurredAt.drop(11).take(5)
                val note = txn.note?.takeIf { it.isNotBlank() }
                Text(
                    text = listOfNotNull(time.takeIf { it.isNotBlank() }, note).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    CurrencyFormatter.formatDiffVnd(txn.signedAmount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = style.tint
                )
                // balance_after có thể null (người xem không được thấy số dư): không hiện dòng này.
                txn.balanceAfter?.let { after ->
                    Text(
                        stringResource(R.string.acc_ui_ledger_balance_after, CurrencyFormatter.formatVnd(after)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun dateKey(offsetDays: Int): String {
    val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offsetDays) }
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

/** "2026-10-14" -> "14/10/2026"; chuỗi lạ giữ nguyên. */
private fun displayDate(key: String): String {
    val parts = key.split("-")
    return if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else key
}

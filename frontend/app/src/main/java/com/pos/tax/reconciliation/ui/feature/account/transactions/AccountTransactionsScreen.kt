package com.pos.tax.reconciliation.ui.feature.account.transactions

import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.theme.SemanticError
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess

@Composable
fun AccountTransactionsScreen(
    viewModel: AccountTransactionsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AccountTransactionsContent(state, viewModel::onEvent, onNavigateBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountTransactionsContent(
    state: AccountTransactionsUiState,
    onEvent: (AccountTransactionsUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = state.accountName.ifBlank { stringResource(R.string.m1_acc_hist_title) },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.account_back_content_description)
                        )
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.isLoading && state.items.isEmpty() ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))

                state.errorMessage != null && state.items.isEmpty() ->
                    Column(
                        Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(state.errorMessage, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = { onEvent(AccountTransactionsUiEvent.OnRefresh) }) {
                            Text(stringResource(R.string.m1_retry))
                        }
                    }

                state.items.isEmpty() ->
                    Text(
                        stringResource(R.string.m1_acc_hist_empty),
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.currentBalance?.let { bal ->
                        item {
                            Text(
                                text = stringResource(R.string.m1_acc_hist_current_balance, CurrencyFormatter.formatVnd(bal)),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                    items(state.items, key = { it.id }) { TransactionRow(it) }
                    item {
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

@Composable
private fun TransactionRow(txn: AccountTransaction) {
    val label = when (txn.txnType) {
        "OPENING" -> stringResource(R.string.m1_acc_txn_opening)
        "ADJUSTMENT" -> stringResource(R.string.m1_acc_txn_adjustment)
        "TRANSFER_OUT" -> stringResource(R.string.m1_acc_txn_transfer_out)
        "TRANSFER_IN" -> stringResource(R.string.m1_acc_txn_transfer_in)
        else -> txn.txnType
    }
    val amountColor = if (txn.signedAmount >= 0) SemanticSuccess else SemanticError
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    txn.occurredAt.take(16).replace('T', ' '),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!txn.note.isNullOrBlank()) {
                    Text(txn.note, style = MaterialTheme.typography.bodySmall)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    CurrencyFormatter.formatDiffVnd(txn.signedAmount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = amountColor
                )
                Text(
                    stringResource(R.string.m1_acc_hist_balance_after, CurrencyFormatter.formatVnd(txn.balanceAfter)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

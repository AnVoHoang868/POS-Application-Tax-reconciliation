package com.pos.tax.reconciliation.ui.feature.pos.invoices

import com.pos.tax.reconciliation.ui.common.PillChip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.ui.common.AppHeroSearchHeader
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.labelRes
import com.pos.tax.reconciliation.ui.feature.pos.overpaidTone
import com.pos.tax.reconciliation.ui.feature.pos.tone

private const val LOAD_MORE_THRESHOLD = 4
private const val ENTRANCE_ITEMS = 8

/** Danh sách hóa đơn: tìm theo mã/khách, lọc theo trạng thái, mở chi tiết. */
@Composable
fun InvoiceListScreen(
    onNavigateBack: () -> Unit,
    onOpenInvoice: (String) -> Unit,
    viewModel: InvoiceListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(InvoiceListUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is InvoiceListUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(effect.message)
                }
            }
        }
    }

    val listState = rememberLazyListState()
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHeroSearchHeader(
                title = stringResource(R.string.pos_invoices_title),
                subtitle = stringResource(R.string.pos_invoices_subtitle),
                onBack = onNavigateBack,
                query = uiState.query,
                onQueryChange = { viewModel.onEvent(InvoiceListUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.pos_invoices_search_hint),
                clearDescription = stringResource(R.string.pos_picker_clear)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            StatusFilterRow(uiState.status) { viewModel.onEvent(InvoiceListUiEvent.OnStatusSelected(it)) }
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                when {
                    uiState.isLoading && uiState.invoices.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.invoices.isEmpty() -> ErrorState(
                        message = uiState.loadError.orEmpty(),
                        retryLabel = stringResource(R.string.pos_retry),
                        onRetry = { viewModel.onEvent(InvoiceListUiEvent.OnRefresh) }
                    )
                    uiState.invoices.isEmpty() -> if (uiState.hasActiveFilter) {
                        EmptyState(Icons.Default.SearchOff, stringResource(R.string.pos_invoices_empty_search))
                    } else {
                        EmptyState(
                            Icons.Default.Receipt,
                            stringResource(R.string.pos_invoices_empty),
                            message = stringResource(R.string.pos_invoices_empty_hint)
                        )
                    }
                    else -> InvoiceList(uiState, listState, viewModel::onEvent, onOpenInvoice)
                }
            }
        }
    }
}

@Composable
private fun StatusFilterRow(selected: InvoiceStatus?, onSelect: (InvoiceStatus?) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        PillChip(stringResource(R.string.pos_invoices_filter_all), selected == null, { onSelect(null) })
        InvoiceStatus.entries.forEach { status ->
            PillChip(stringResource(status.labelRes()), selected == status, { onSelect(status) })
        }
    }
}

@Composable
private fun InvoiceList(
    state: InvoiceListUiState,
    listState: LazyListState,
    onEvent: (InvoiceListUiEvent) -> Unit,
    onOpenInvoice: (String) -> Unit
) {
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, state.nextCursor) {
        if (nearEnd && state.nextCursor != null) onEvent(InvoiceListUiEvent.OnLoadMore)
    }
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(state.invoices, key = { _, i -> i.id }) { index, invoice ->
            val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
            InvoiceCard(invoice, entrance) { onOpenInvoice(invoice.id) }
        }
        if (state.isLoadingMore) {
            item(key = "loading_more") {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

@Composable
private fun InvoiceCard(invoice: InvoiceSummary, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = invoice.code,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (invoice.hasOverpaid) {
                    AppStatusChip(stringResource(R.string.pos_overpaid_chip), invoice.overpaidStatus.overpaidTone())
                    Spacer(Modifier.width(6.dp))
                }
                AppStatusChip(stringResource(invoice.status.labelRes()), invoice.status.tone())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = invoice.customerName ?: stringResource(R.string.pos_customer_anonymous),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = CurrencyFormatter.formatVnd(invoice.paymentAmount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = listOfNotNull(
                    IsoDate.formatDateTime(invoice.createdTime).takeIf { it.isNotBlank() },
                    invoice.createdByName
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

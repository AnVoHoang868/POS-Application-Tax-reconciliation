package com.pos.tax.reconciliation.ui.feature.returns.lookup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHeroSearchHeader
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.returns.lookup.components.LookupInvoiceCard

private const val ENTRANCE_ITEMS = 8

/** Bước 1 của trả hàng: tìm và chọn hóa đơn gốc. */
@Composable
fun ReturnLookupScreen(
    onNavigateBack: () -> Unit,
    onSelectInvoice: (invoiceId: String, invoiceCode: String) -> Unit,
    viewModel: ReturnLookupViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ReturnLookupContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onSelectInvoice = onSelectInvoice
    )
}

@Composable
private fun ReturnLookupContent(
    uiState: ReturnLookupUiState,
    onEvent: (ReturnLookupUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onSelectInvoice: (invoiceId: String, invoiceCode: String) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHeroSearchHeader(
                title = stringResource(R.string.returns_lookup_title),
                subtitle = stringResource(R.string.returns_lookup_subtitle),
                onBack = onNavigateBack,
                query = uiState.query,
                onQueryChange = { onEvent(ReturnLookupUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.returns_lookup_hint),
                clearDescription = stringResource(R.string.returns_clear_query)
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).padding(top = 8.dp)) {
            when {
                uiState.isLoading && uiState.invoices.isEmpty() -> LoadingState()
                uiState.loadError != null -> ErrorState(
                    message = uiState.loadError.orEmpty(),
                    retryLabel = stringResource(R.string.returns_retry),
                    onRetry = { onEvent(ReturnLookupUiEvent.OnRetry) }
                )
                !uiState.hasSearched -> EmptyState(Icons.Default.Search, stringResource(R.string.returns_lookup_start))
                uiState.invoices.isEmpty() -> EmptyState(
                    Icons.Default.SearchOff,
                    stringResource(R.string.returns_lookup_empty),
                    message = stringResource(R.string.returns_lookup_empty_hint)
                )
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(uiState.invoices, key = { _, i -> i.invoiceId }) { index, invoice ->
                        val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
                        LookupInvoiceCard(invoice, entrance) { onSelectInvoice(invoice.invoiceId, invoice.invoiceCode) }
                    }
                }
            }
        }
    }
}

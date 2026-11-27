package com.pos.tax.reconciliation.ui.feature.reports.productinvoices

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportDetailScaffold
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportPaging
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportConnectivityEffect
import com.pos.tax.reconciliation.ui.feature.reports.components.invoices.invoiceItems
import com.pos.tax.reconciliation.ui.feature.reports.components.rangeText

/** Invoices behind one product of the top list (route `report_product_invoices`); a tap opens one read-only. */
@Composable
fun ProductInvoicesScreen(onNavigateBack: () -> Unit, onOpenInvoice: (String) -> Unit, viewModel: ProductInvoicesViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ReportConnectivityEffect { viewModel.onEvent(ProductInvoicesUiEvent.OnConnectivityChanged(it)) }
    ProductInvoicesContent(uiState, viewModel::onEvent, onNavigateBack, onOpenInvoice, snackbarHostState)
}

@Composable
fun ProductInvoicesContent(
    uiState: ProductInvoicesUiState,
    onEvent: (ProductInvoicesUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenInvoice: (String) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    ReportDetailScaffold(
        title = uiState.productName.ifBlank { stringResource(R.string.rep_card_products) },
        access = uiState.access, isOnline = uiState.isOnline, isReloading = false,
        onBack = onNavigateBack, snackbarHostState = snackbarHostState,
        period = uiState.period, onPeriod = { onEvent(ProductInvoicesUiEvent.OnPeriod(it)) },
        paging = ReportPaging(uiState.invoices.hasMore, uiState.invoices.items.size) { onEvent(ProductInvoicesUiEvent.OnLoadMore) }
    ) {
        item(key = "inv_title") {
            Text(stringResource(R.string.rep_inv_list_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        invoiceItems(
            uiState.invoices,
            emptyMessage = { stringResource(R.string.rep_inv_empty_product, rangeText(uiState.period.range)) },
            onRetry = { onEvent(ProductInvoicesUiEvent.OnRetry) },
            onPickRange = { onEvent(ProductInvoicesUiEvent.OnPeriod(PeriodEvent.OnOpenPicker)) },
            onOpen = onOpenInvoice
        )
    }
}

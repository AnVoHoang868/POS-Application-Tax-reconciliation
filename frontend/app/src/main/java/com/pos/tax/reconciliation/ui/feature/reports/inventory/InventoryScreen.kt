package com.pos.tax.reconciliation.ui.feature.reports.inventory

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.InventoryFilter
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportDetailScaffold
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportListFooter
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportPaging
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportScreenEffects
import com.pos.tax.reconciliation.ui.feature.reports.components.inventory.InventoryRow
import com.pos.tax.reconciliation.ui.feature.reports.components.inventory.InventorySummary
import com.pos.tax.reconciliation.ui.feature.reports.components.inventory.InventoryTabs
import com.pos.tax.reconciliation.ui.feature.reports.components.sectionItems

/** Stock sub screen (route `report_inventory`): today's valuation, not tied to any period (so no period bar). */
@Composable
fun InventoryScreen(
    onNavigateBack: () -> Unit,
    onOpenProduct: (String) -> Unit = {},
    viewModel: InventoryViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ReportScreenEffects(viewModel.uiEffect, snackbarHostState) { viewModel.onEvent(InventoryUiEvent.OnConnectivityChanged(it)) }
    InventoryContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState, onOpenProduct)
}

/** The three tabs and the search box, then the summary and the paged list for the chosen tab. A row opens the product. */
@Composable
fun InventoryContent(
    uiState: InventoryUiState,
    onEvent: (InventoryUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState,
    onOpenProduct: (String) -> Unit = {}
) {
    ReportDetailScaffold(
        title = stringResource(R.string.rep_card_inventory),
        access = uiState.access, isOnline = uiState.isOnline, isReloading = uiState.inventory.isReloading,
        onBack = onNavigateBack, snackbarHostState = snackbarHostState,
        paging = ReportPaging(uiState.hasMore, uiState.inventory.data?.items?.size ?: 0) { onEvent(InventoryUiEvent.OnLoadMore) }
    ) {
        item(key = "inv_tabs") {
            InventoryTabs(uiState.filter, { onEvent(InventoryUiEvent.OnFilterChanged(it)) })
        }
        item(key = "inv_search") {
            AppSearchField(
                query = uiState.search, onQueryChange = { onEvent(InventoryUiEvent.OnSearchChanged(it)) },
                placeholder = stringResource(R.string.rep_inv_stock_search_hint), clearDescription = stringResource(R.string.pos_picker_clear),
                modifier = Modifier.fillMaxWidth().testTag("rep_inv_stock_search")
            )
        }
        val searching = uiState.search.isNotBlank()
        sectionItems(
            key = "inventory", section = uiState.inventory,
            onRetry = { onEvent(InventoryUiEvent.OnRetry) }, onPickRange = {},
            isEmpty = { it.items.isEmpty() },
            emptyTitle = when {
                searching -> R.string.rep_inv_stock_search_empty_title
                uiState.filter == InventoryFilter.LOW -> R.string.rep_inv_empty_low_title
                uiState.filter == InventoryFilter.OUT -> R.string.rep_inv_empty_out_title
                else -> R.string.rep_empty_inventory_title
            },
            emptyMessage = {
                stringResource(
                    when {
                        searching -> R.string.rep_inv_stock_search_empty_message
                        uiState.filter == InventoryFilter.LOW -> R.string.rep_inv_empty_low_message
                        uiState.filter == InventoryFilter.OUT -> R.string.rep_inv_empty_out_message
                        else -> R.string.rep_empty_inventory_message
                    }
                )
            }
        ) { page ->
            if (uiState.filter == InventoryFilter.VALUE && !searching) {
                item(key = "inv_summary") { InventorySummary(page, uiState.hasMore) }
            }
            itemsIndexed(page.items, key = { _, it -> "inv_${it.productId}" }) { _, item ->
                InventoryRow(item, page.totalValue, uiState.filter, onClick = { onOpenProduct(item.productId) })
            }
            item(key = "inv_footer") { ReportListFooter(uiState.loadingMore, uiState.moreFailed, onRetry = { onEvent(InventoryUiEvent.OnLoadMore) }) }
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.reports.inventory

import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import com.pos.tax.reconciliation.ui.common.SwitchRow
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportDetailScaffold
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportListFooter
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportPaging
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportScreenEffects
import com.pos.tax.reconciliation.ui.feature.reports.components.inventory.InventoryRow
import com.pos.tax.reconciliation.ui.feature.reports.components.inventory.InventorySummary
import com.pos.tax.reconciliation.ui.feature.reports.components.sectionItems

/** Stock sub screen (route `report_inventory`): today's valuation, not tied to any period (so no period bar). */
@Composable
fun InventoryScreen(onNavigateBack: () -> Unit, viewModel: InventoryViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ReportScreenEffects(viewModel.uiEffect, snackbarHostState) { viewModel.onEvent(InventoryUiEvent.OnConnectivityChanged(it)) }
    InventoryContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

/** Totals, the "show empty shelves" switch and the paged list by value. */
@Composable
fun InventoryContent(
    uiState: InventoryUiState,
    onEvent: (InventoryUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    ReportDetailScaffold(
        title = stringResource(R.string.rep_card_inventory),
        access = uiState.access, isOnline = uiState.isOnline, isReloading = uiState.inventory.isReloading,
        onBack = onNavigateBack, snackbarHostState = snackbarHostState,
        paging = ReportPaging(uiState.hasMore, uiState.inventory.data?.items?.size ?: 0) { onEvent(InventoryUiEvent.OnLoadMore) }
    ) {
        item(key = "inv_zero") {
            SwitchRow(
                title = stringResource(R.string.rep_inv_include_zero),
                supporting = stringResource(R.string.rep_inv_include_zero_hint),
                checked = uiState.includeZero,
                onCheckedChange = { onEvent(InventoryUiEvent.OnIncludeZeroChanged(it)) },
                leadingIcon = Icons.Default.Inventory2,
                modifier = Modifier.testTag("rep_inv_include_zero")
            )
        }
        sectionItems(
            key = "inventory", section = uiState.inventory,
            onRetry = { onEvent(InventoryUiEvent.OnRetry) }, onPickRange = {},
            isEmpty = { it.items.isEmpty() && it.productCount == 0 },
            emptyTitle = R.string.rep_empty_inventory_title,
            emptyMessage = { stringResource(R.string.rep_empty_inventory_message) }
        ) { page ->
            item(key = "inv_summary") { InventorySummary(page) }
            items(page.items, key = { "inv_${it.productId}" }) { item ->
                InventoryRow(item)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            item(key = "inv_footer") { ReportListFooter(uiState.loadingMore, uiState.moreFailed, onRetry = { onEvent(InventoryUiEvent.OnLoadMore) }) }
        }
    }
}

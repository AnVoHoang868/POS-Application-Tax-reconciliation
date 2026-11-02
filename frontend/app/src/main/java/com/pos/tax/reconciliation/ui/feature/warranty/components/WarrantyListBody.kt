package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyBrowse
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.ArtErrorState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.ErrorKind
import com.pos.tax.reconciliation.ui.common.LoadMoreOnNearEnd
import com.pos.tax.reconciliation.ui.feature.warranty.ResultHeader
import com.pos.tax.reconciliation.ui.feature.warranty.WarrantyLoadError
import com.pos.tax.reconciliation.ui.feature.warranty.WarrantyUiEvent
import com.pos.tax.reconciliation.ui.feature.warranty.WarrantyUiState
import com.pos.tax.reconciliation.ui.feature.warranty.resultHeader
import com.pos.tax.reconciliation.ui.feature.warranty.showMatchChips
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing



/** Vùng nội dung W1: không quyền, lỗi trang đầu, hoặc danh sách (tải, rỗng, thẻ) trong kéo-để-làm-mới. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WarrantyListBody(
    uiState: WarrantyUiState,
    listState: LazyListState,
    onEvent: (WarrantyUiEvent) -> Unit,
    onBackToMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        uiState.noPermission -> NoPermission(onBackToMenu, modifier)
        uiState.loadError != null && !uiState.isLoading -> Column(modifier.fillMaxSize()) {
            if (!uiState.isSearchMode) {
                WarrantyBrowseControls(uiState.browse, true, { onEvent(WarrantyUiEvent.OnBrowseSelected(it)) }, Modifier.padding(PosSpacing.l))
            }
            val kind = if (uiState.loadError == WarrantyLoadError.Network) ErrorKind.Network else ErrorKind.Server
            ArtErrorState(
                kind = kind,
                title = stringResource(if (kind == ErrorKind.Network) R.string.m6_error_network_title else R.string.m6_error_title),
                message = stringResource(if (kind == ErrorKind.Network) R.string.m6_err_offline_search else R.string.m6_error_title),
                retryLabel = stringResource(R.string.m6_error_retry),
                onRetry = { onEvent(WarrantyUiEvent.OnRetry) }
            )
        }
        else -> {
            LoadMoreOnNearEnd(listState, uiState.nextCursor != null, threshold = 5) { onEvent(WarrantyUiEvent.OnLoadMore) }
            PullToRefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = { onEvent(WarrantyUiEvent.OnRefresh) }, modifier = modifier) {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
                    contentPadding = PaddingValues(start = PosSpacing.l, end = PosSpacing.l, top = PosSpacing.s, bottom = PosSpacing.xl),
                    modifier = Modifier.fillMaxSize()
                ) { listContent(uiState, onEvent) }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun LazyListScope.listContent(uiState: WarrantyUiState, onEvent: (WarrantyUiEvent) -> Unit) {
    if (uiState.rateLimited) {
        item(key = "rate") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs),
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            ) {
                Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.m6_err_rate_banner), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (!uiState.isSearchMode) {
        stickyHeader(key = "controls") {
            WarrantyBrowseControls(
                uiState.browse, true, { onEvent(WarrantyUiEvent.OnBrowseSelected(it)) },
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(vertical = PosSpacing.s)
            )
        }
    }
    when {
        uiState.isLoading -> item(key = "skeleton") { WarrantySkeletonCards(5) }
        uiState.items.isEmpty() -> item(key = "empty") { EmptyResult(uiState, onEvent) }
        else -> resultItems(uiState, onEvent)
    }
}

private fun LazyListScope.resultItems(uiState: WarrantyUiState, onEvent: (WarrantyUiEvent) -> Unit) {
    val dim = if (uiState.showStale) 0.6f else 1f
    val total = uiState.total ?: uiState.items.size.toLong()
    val header = if (uiState.isSearchMode) resultHeader(uiState.items) else ResultHeader.None
    item(key = "count") {
        val text = if (uiState.isSearchMode) {
            stringResource(R.string.m6_result_summary, total.toInt(), uiState.activeQuery.orEmpty())
        } else stringResource(R.string.m6_total_count, total.toInt())
        WarrantyCountLine(text, if (uiState.isSearchMode) uiState.mix else null, Modifier.alpha(dim))
    }
    if (header != ResultHeader.None) item(key = "group") { WarrantyGroupHeader(header, uiState.total, Modifier.alpha(dim)) }
    val chips = showMatchChips(uiState.items)
    items(uiState.items, key = { it.invoiceDetailId }) { item ->
        WarrantyDeviceCard(
            item = item,
            onClick = { onEvent(WarrantyUiEvent.OnItemClicked(item)) },
            modifier = Modifier.alpha(dim),
            showCustomer = header !is ResultHeader.Customer,
            showMatchChip = chips
        )
    }
    when {
        uiState.isLoadingMore -> item(key = "more") { WarrantySkeletonCards(1, tag = "m6_skeleton_more") }
        uiState.loadMoreError -> item(key = "more_error") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Text(stringResource(R.string.m6_error_load_more), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { onEvent(WarrantyUiEvent.OnRetryLoadMore) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.m6_error_retry))
                }
            }
        }
    }
}

@Composable
private fun EmptyResult(uiState: WarrantyUiState, onEvent: (WarrantyUiEvent) -> Unit) {
    if (uiState.isSearchMode) {
        ArtEmptyState(
            art = { EmptyArt(Icons.Default.QrCodeScanner, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m6_empty_search_title, uiState.activeQuery.orEmpty()),
            message = stringResource(R.string.m6_empty_search_tip),
            primary = {
                Button(onClick = { onEvent(WarrantyUiEvent.OnScanClicked) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.m6_empty_cta_rescan))
                }
            },
            secondary = {
                OutlinedButton(onClick = { onEvent(WarrantyUiEvent.OnClear) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.m6_empty_cta_clear))
                }
            }
        )
        return
    }
    val title = when (uiState.browse) {
        WarrantyBrowse.ACTIVE -> R.string.m6_empty_active_title
        WarrantyBrowse.EXPIRING -> R.string.m6_empty_expiring_title
        WarrantyBrowse.EXPIRED -> R.string.m6_empty_expired_title
        WarrantyBrowse.RETURNED -> R.string.m6_empty_returned_title
        WarrantyBrowse.NO_WARRANTY -> R.string.m6_empty_none_title
    }
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Inventory2, CashflowKind.Neutral, badges = false) },
        title = stringResource(title),
        primary = {
            Button(onClick = { onEvent(WarrantyUiEvent.OnManualEntry) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.m6_empty_cta_search))
            }
        }
    )
}

@Composable
private fun NoPermission(onBackToMenu: () -> Unit, modifier: Modifier) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
        title = stringResource(R.string.m6_err_permission),
        modifier = modifier.fillMaxSize(),
        primary = {
            Button(onClick = onBackToMenu, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.m6_err_back_to_menu)) }
        }
    )
}


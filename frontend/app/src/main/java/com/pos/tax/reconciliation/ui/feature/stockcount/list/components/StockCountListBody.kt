package com.pos.tax.reconciliation.ui.feature.stockcount.list.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentStatus
import com.pos.tax.reconciliation.ui.feature.stockcount.list.StockCountListUiEvent
import com.pos.tax.reconciliation.ui.feature.stockcount.list.StockCountListUiState
import com.pos.tax.reconciliation.ui.common.entrance

private const val LOAD_MORE_THRESHOLD = 4
private const val ENTRANCE_ITEMS = 8

/** Danh sách phiếu: tự tải thêm khi cuộn gần cuối. */
@Composable
internal fun StockCountListBody(
    state: StockCountListUiState,
    onEvent: (StockCountListUiEvent) -> Unit,
    onOpenAdjustment: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, state.nextCursor) {
        if (nearEnd && state.nextCursor != null) onEvent(StockCountListUiEvent.OnLoadMore)
    }
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
        modifier = modifier.fillMaxSize()
    ) {
        itemsIndexed(state.items, key = { _, item -> item.id }) { index, item ->
            val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
            StockCountCard(
                summary = item,
                emphasize = state.canApprove && item.status == AdjustmentStatus.DRAFT,
                modifier = entrance,
                onClick = { onOpenAdjustment(item.id) }
            )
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

@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pos.tax.reconciliation.ui.feature.cashbook.list.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.common.LocalReduceMotion
import com.pos.tax.reconciliation.ui.common.PosMotion
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ExpenseListUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ExpenseListUiState
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ListRow
import com.pos.tax.reconciliation.ui.feature.cashbook.list.buildRows
import kotlinx.coroutines.delay

internal const val LOAD_MORE_THRESHOLD = 4

/**
 * Danh sách phiếu: thẻ tổng, bộ lọc, rồi các nhóm ngày (tiêu đề dính đỉnh + hàng liền nhau trong một thẻ chung).
 * `key` ổn định (id phiếu, `d_ngày`), `contentType` cho tiêu đề/hàng/chân để tái dùng composable; hàng mới
 * nổi bật ~0,9 s và được cuộn vào tầm nhìn khi vừa lập từ form.
 */
@Composable
internal fun ExpenseListBody(
    uiState: ExpenseListUiState,
    listState: LazyListState,
    onEvent: (ExpenseListUiEvent) -> Unit,
    onOpenExpense: (String) -> Unit,
    bottomPadding: Dp
) {
    val rows = remember(uiState.items, uiState.nextCursor) { buildRows(uiState.items, hasMore = uiState.nextCursor != null) }
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, uiState.nextCursor) {
        if (nearEnd && uiState.nextCursor != null) onEvent(ExpenseListUiEvent.OnLoadMore)
    }
    HighlightEffect(uiState.highlightId, rows, listState) { onEvent(ExpenseListUiEvent.OnHighlightConsumed) }
    val animateItems = !LocalReduceMotion.current
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "summary", contentType = "summary") {
            if (uiState.isLoading && uiState.items.isEmpty()) {
                ListSkeleton()
            } else if (uiState.summary != null) {
                CashflowSummaryCard(uiState.summary)
            }
        }
        item(key = "filters", contentType = "filters") {
            androidx.compose.foundation.layout.Box(Modifier.padding(top = 16.dp)) { ExpenseFilters(uiState, onEvent) }
        }
        when {
            uiState.isLoading && uiState.items.isEmpty() -> Unit
            uiState.items.isEmpty() -> item(key = "empty_filter", contentType = "empty") { EmptyFiltered(onEvent) }
            else -> {
                rows.forEach { row ->
                    when (row) {
                        is ListRow.Day -> stickyHeader(key = row.key, contentType = "day") {
                            StickyDayHeader(row, uiState.today)
                        }
                        is ListRow.Item -> item(key = row.expense.id, contentType = "item") {
                            ExpenseRowCard(
                                expense = row.expense,
                                position = row.position,
                                showIncomePrefix = uiState.filter.type == null,
                                highlighted = uiState.highlightId == row.expense.id,
                                onClick = { onOpenExpense(row.expense.id) },
                                modifier = if (animateItems) Modifier.animateItem() else Modifier
                            )
                        }
                    }
                }
                item(key = "footer", contentType = "footer") { ListFooter(uiState, onEvent) }
            }
        }
    }
}

/**
 * Hàng vừa lập: cuộn vào tầm nhìn nếu chưa thấy, giữ nổi bật ~0,9 s (vào 150 ms, ra 750 ms) rồi báo đã xong.
 * Không cuộn khi hàng đã hiển thị; không chặn thao tác.
 */
@Composable
private fun HighlightEffect(highlightId: String?, rows: List<ListRow>, listState: LazyListState, onDone: () -> Unit) {
    val reduce = LocalReduceMotion.current
    LaunchedEffect(highlightId, rows) {
        if (highlightId == null) return@LaunchedEffect
        // Chưa có trong danh sách (tải xong sẽ chạy lại hiệu ứng này khi rows đổi): chờ.
        val index = rows.indexOfFirst { it is ListRow.Item && it.expense.id == highlightId }
        if (index < 0) return@LaunchedEffect
        // +2: thẻ tổng và bộ lọc nằm trước các dòng.
        val target = index + 2
        val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == target }
        if (!visible) listState.animateScrollToItem(target)
        delay(PosMotion.SHORT.toLong())
        if (!reduce) onDone() else { delay(900); onDone() }
    }
}

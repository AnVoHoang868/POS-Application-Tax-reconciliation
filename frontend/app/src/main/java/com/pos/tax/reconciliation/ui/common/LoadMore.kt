package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

/**
 * Gần cuối danh sách (còn <= [threshold] mục) và còn trang sau thì gọi [onLoadMore]; nơi gọi tự chặn gọi trùng.
 * Dùng chung cho các danh sách phân trang theo cursor.
 */
@Composable
fun LoadMoreOnNearEnd(
    listState: LazyListState,
    hasMore: Boolean,
    threshold: Int = 4,
    /** Khóa chạy lại hiệu ứng khi đổi (cursor): sau mỗi trang mới mà vẫn gần cuối thì tải tiếp. */
    key: Any? = hasMore,
    onLoadMore: () -> Unit
) {
    val nearEnd by remember(threshold) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - threshold
        }
    }
    LaunchedEffect(nearEnd, hasMore, key) { if (nearEnd && hasMore) onLoadMore() }
}

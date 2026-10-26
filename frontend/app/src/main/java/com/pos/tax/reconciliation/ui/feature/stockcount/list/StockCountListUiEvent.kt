package com.pos.tax.reconciliation.ui.feature.stockcount.list

import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentStatus

sealed interface StockCountListUiEvent {
    /** Quay lại từ chi tiết/form thì tải lại để thấy trạng thái mới. */
    data object OnScreenResumed : StockCountListUiEvent
    data object OnRefresh : StockCountListUiEvent
    data class OnStatusSelected(val status: AdjustmentStatus?) : StockCountListUiEvent
    data object OnLoadMore : StockCountListUiEvent
}

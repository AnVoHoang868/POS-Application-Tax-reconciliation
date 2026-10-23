package com.pos.tax.reconciliation.ui.feature.pos.picker

import com.pos.tax.reconciliation.domain.model.product.CatalogProduct

data class PosProductPickerUiState(
    val query: String = "",
    val products: List<CatalogProduct> = emptyList(),
    val isRefreshing: Boolean = false,
    /** Đang hỏi máy chủ vì bộ đệm không có kết quả. */
    val isSearchingRemote: Boolean = false,
    /** Lỗi tải danh mục lần gần nhất (hiện khi bộ đệm trống để biết vì sao không có sản phẩm). */
    val syncError: String? = null
)

sealed interface PosProductPickerUiEvent {
    data class OnQueryChanged(val value: String) : PosProductPickerUiEvent
    /** Kéo/nhấn làm mới: đồng bộ lại danh mục từ máy chủ. */
    data object OnRefresh : PosProductPickerUiEvent
}

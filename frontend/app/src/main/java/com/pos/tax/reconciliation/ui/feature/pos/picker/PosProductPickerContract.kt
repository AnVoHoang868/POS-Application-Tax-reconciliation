package com.pos.tax.reconciliation.ui.feature.pos.picker

import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct

data class PosProductPickerUiState(
    val query: String = "",
    val products: List<CatalogProduct> = emptyList(),
    val isRefreshing: Boolean = false,
    /** Đang hỏi máy chủ vì bộ đệm không có kết quả. */
    val isSearchingRemote: Boolean = false,
    /** Lỗi tải danh mục lần gần nhất (hiện khi bộ đệm trống để biết vì sao không có sản phẩm). */
    val syncError: String? = null,
    /** Tồn bán được của các sản phẩm đang hiện, hỏi máy chủ (bộ đệm không lưu tồn); thiếu mã là chưa biết. */
    val stock: Map<String, StockLevel> = emptyMap()
)

sealed interface PosProductPickerUiEvent {
    data class OnQueryChanged(val value: String) : PosProductPickerUiEvent
    /** Kéo/nhấn làm mới: đồng bộ lại danh mục từ máy chủ. */
    data object OnRefresh : PosProductPickerUiEvent
    /** Bảng chọn vừa mở lại: ViewModel sống theo màn bán hàng nên số tồn lần trước có thể đã cũ. */
    data object OnShown : PosProductPickerUiEvent
}

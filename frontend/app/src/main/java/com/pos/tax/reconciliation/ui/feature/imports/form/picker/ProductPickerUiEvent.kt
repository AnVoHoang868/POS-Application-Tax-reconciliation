package com.pos.tax.reconciliation.ui.feature.imports.form.picker

sealed interface ProductPickerUiEvent {
    /** Mỗi lần mở bảng chọn thì tải lại để thấy sản phẩm vừa tạo. */
    data object OnShown : ProductPickerUiEvent
    data class OnQueryChanged(val value: String) : ProductPickerUiEvent
    data object OnLoadMore : ProductPickerUiEvent
}

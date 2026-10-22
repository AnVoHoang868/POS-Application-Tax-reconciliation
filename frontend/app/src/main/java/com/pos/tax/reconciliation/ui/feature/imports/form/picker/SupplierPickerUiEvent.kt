package com.pos.tax.reconciliation.ui.feature.imports.form.picker

sealed interface SupplierPickerUiEvent {
    /** Mỗi lần mở bảng chọn thì tải lại để thấy nhà cung cấp vừa thêm. */
    data object OnShown : SupplierPickerUiEvent
    data class OnQueryChanged(val value: String) : SupplierPickerUiEvent
    data object OnLoadMore : SupplierPickerUiEvent
}

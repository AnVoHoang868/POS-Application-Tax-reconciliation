package com.pos.tax.reconciliation.ui.feature.imports.detail

sealed interface ImportDetailUiEffect {
    data class ShowToast(val message: String) : ImportDetailUiEffect
    /** Đã hủy xong: màn hiện thông báo thành công. */
    data object Cancelled : ImportDetailUiEffect
}

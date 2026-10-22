package com.pos.tax.reconciliation.ui.feature.imports.form

sealed interface ImportFormUiEffect {
    data class ShowToast(val message: String) : ImportFormUiEffect
    data class ShowMessageRes(@androidx.annotation.StringRes val resId: Int) : ImportFormUiEffect
    /** Lưu xong: màn thông báo và quay về danh sách. */
    data class Saved(val receiptCode: String) : ImportFormUiEffect
}

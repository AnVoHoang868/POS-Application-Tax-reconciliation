package com.pos.tax.reconciliation.ui.feature.stockcount.form

import androidx.annotation.StringRes

sealed interface StockCountFormUiEffect {
    data class ShowMessage(val message: String) : StockCountFormUiEffect
    data class ShowMessageRes(@StringRes val resId: Int) : StockCountFormUiEffect
    /** Lưu xong: màn gọi onSaved(id) để điều hướng. */
    data class Saved(val adjustmentId: String) : StockCountFormUiEffect
}

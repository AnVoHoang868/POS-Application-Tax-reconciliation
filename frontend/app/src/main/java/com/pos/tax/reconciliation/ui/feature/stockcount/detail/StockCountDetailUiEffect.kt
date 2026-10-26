package com.pos.tax.reconciliation.ui.feature.stockcount.detail

import androidx.annotation.StringRes

sealed interface StockCountDetailUiEffect {
    data class ShowMessage(val message: String) : StockCountDetailUiEffect
    data class ShowMessageRes(@StringRes val resId: Int) : StockCountDetailUiEffect
}

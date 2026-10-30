package com.pos.tax.reconciliation.ui.feature.stockcount.list

sealed interface StockCountListUiEffect {
    data class ShowMessage(val message: String) : StockCountListUiEffect
}

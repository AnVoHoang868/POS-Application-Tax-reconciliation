package com.pos.tax.reconciliation.ui.feature.stockcount.form

/** Bảng đang mở trên màn lập phiếu. */
sealed interface StockCountFormSheet {
    data object None : StockCountFormSheet
    data object ProductPicker : StockCountFormSheet
    data class Editor(val editor: CountLineEditor) : StockCountFormSheet
}

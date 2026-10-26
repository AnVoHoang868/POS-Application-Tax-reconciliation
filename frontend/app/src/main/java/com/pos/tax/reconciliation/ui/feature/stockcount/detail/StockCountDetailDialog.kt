package com.pos.tax.reconciliation.ui.feature.stockcount.detail

/** Hộp thoại đang mở trên màn chi tiết phiếu. */
sealed interface StockCountDetailDialog {
    data object None : StockCountDetailDialog
    data object Approve : StockCountDetailDialog
    data object Cancel : StockCountDetailDialog
}

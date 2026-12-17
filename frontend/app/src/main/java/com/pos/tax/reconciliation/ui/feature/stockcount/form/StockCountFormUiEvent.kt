package com.pos.tax.reconciliation.ui.feature.stockcount.form

import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType
import com.pos.tax.reconciliation.domain.model.stockcount.LineKey

sealed interface StockCountFormUiEvent {
    data object OnRetryLoad : StockCountFormUiEvent
    data class OnTypeSelected(val type: AdjustmentType) : StockCountFormUiEvent
    data class OnReasonChanged(val value: String) : StockCountFormUiEvent
    data object OnAddProductClick : StockCountFormUiEvent
    data object OnSheetDismiss : StockCountFormUiEvent
    data class OnProductPicked(val product: Product) : StockCountFormUiEvent
    data class OnBarcodeScanned(val code: String) : StockCountFormUiEvent
    data class OnEditLine(val key: LineKey) : StockCountFormUiEvent
    data class OnEditorBatchSelected(val batchId: String) : StockCountFormUiEvent
    data class OnEditorNewBatchToggled(val enabled: Boolean) : StockCountFormUiEvent
    data class OnEditorNewBatchCodeChanged(val value: String) : StockCountFormUiEvent
    data class OnEditorNewBatchExpiryPicked(val pickerMillis: Long) : StockCountFormUiEvent
    data class OnEditorQuantityChanged(val value: String) : StockCountFormUiEvent
    data object OnEditorBatchesRetry : StockCountFormUiEvent
    data object OnEditorConfirm : StockCountFormUiEvent
    data class OnRemoveLineClick(val key: LineKey) : StockCountFormUiEvent
    data object OnConfirmRemoveLine : StockCountFormUiEvent
    data object OnDismissRemoveLine : StockCountFormUiEvent
    data object OnSaveClick : StockCountFormUiEvent
}

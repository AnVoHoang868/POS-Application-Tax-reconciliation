package com.pos.tax.reconciliation.ui.feature.products.scanner

data class ScannerUiState(
    val isSearching: Boolean = false,
    /** Mã vừa quét nhưng chưa có trong cửa hàng. */
    val notFoundBarcode: String? = null,
    val errorMessage: String? = null,
    val canWrite: Boolean = false
)

sealed interface ScannerUiEffect {
    data class OpenProduct(val productId: String) : ScannerUiEffect
}

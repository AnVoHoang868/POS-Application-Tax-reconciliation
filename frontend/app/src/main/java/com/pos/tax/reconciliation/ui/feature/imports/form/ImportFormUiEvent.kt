package com.pos.tax.reconciliation.ui.feature.imports.form

import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.supplier.Supplier

sealed interface ImportFormUiEvent {
    /** Vừa tạo xong nhà cung cấp mới từ bảng chọn: tải và chọn luôn nhà cung cấp đó. */
    data class OnSupplierCreated(val supplierId: String) : ImportFormUiEvent

    /** Mã vạch quét được từ màn quét: tìm sản phẩm rồi mở bảng nhập dòng hàng. */
    data class OnBarcodeScanned(val code: String) : ImportFormUiEvent

    data object OnSupplierClick : ImportFormUiEvent
    data class OnSupplierPicked(val supplier: Supplier) : ImportFormUiEvent

    data object OnAddLineClick : ImportFormUiEvent
    data class OnProductPicked(val product: Product) : ImportFormUiEvent
    data object OnQuickAddClick : ImportFormUiEvent
    data class OnQuickAddCreated(val product: Product) : ImportFormUiEvent
    data class OnEditLine(val key: String) : ImportFormUiEvent
    data class OnLineConfirmed(val line: ImportFormLine) : ImportFormUiEvent
    data class OnRemoveLineClick(val key: String) : ImportFormUiEvent
    data object OnConfirmRemoveLine : ImportFormUiEvent
    data object OnDismissRemoveLine : ImportFormUiEvent
    data object OnSheetDismiss : ImportFormUiEvent

    data class OnPayModeSelected(val mode: PayMode) : ImportFormUiEvent
    data class OnPaidChanged(val value: String) : ImportFormUiEvent
    data class OnAccountSelected(val accountId: String) : ImportFormUiEvent
    data class OnDueDatePicked(val pickerMillis: Long) : ImportFormUiEvent
    data object OnDueDateCleared : ImportFormUiEvent
    data class OnImportDatePicked(val pickerMillis: Long) : ImportFormUiEvent
    data object OnImportDateCleared : ImportFormUiEvent
    data class OnNoteChanged(val value: String) : ImportFormUiEvent
    data object OnToggleOptions : ImportFormUiEvent

    data object OnReviewClick : ImportFormUiEvent
    data object OnDismissReview : ImportFormUiEvent
    data object OnConfirmSave : ImportFormUiEvent
    data object OnRetryAccounts : ImportFormUiEvent
}

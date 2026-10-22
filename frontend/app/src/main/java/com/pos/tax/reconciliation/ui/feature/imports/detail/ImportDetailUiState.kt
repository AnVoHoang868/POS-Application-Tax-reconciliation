package com.pos.tax.reconciliation.ui.feature.imports.detail

import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDetail

data class ImportDetailUiState(
    /** import.create: được hủy phiếu. */
    val canCancel: Boolean = false,
    val detail: ImportReceiptDetail? = null,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val showCancelDialog: Boolean = false,
    val cancelReason: String = "",
    val isCancelling: Boolean = false,
    /** Có giá trị khi máy chủ từ chối hủy: hiện hộp thoại giải thích. */
    val cancelBlock: ImportCancelBlock? = null
) {
    val canShowCancelButton: Boolean get() = canCancel && detail?.receipt?.isCancelled == false
    val canConfirmCancel: Boolean get() = cancelReason.isNotBlank() && !isCancelling
}

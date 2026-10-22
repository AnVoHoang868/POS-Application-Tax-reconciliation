package com.pos.tax.reconciliation.ui.feature.imports.list

import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptFilter
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptStatus

/** Bộ lọc nhanh trên danh sách phiếu nhập; chọn một cái tại một thời điểm. */
enum class ImportQuickFilter(val status: ImportReceiptStatus?) {
    ALL(null),
    COMPLETED(ImportReceiptStatus.COMPLETED),
    CANCELLED(ImportReceiptStatus.CANCELLED);

    fun toFilter(query: String) = ImportReceiptFilter(query = query.trim(), status = status)
}

package com.pos.tax.reconciliation.domain.model.importreceipt

data class ImportReceiptFilter(
    /** Tìm theo mã phiếu. */
    val query: String = "",
    val supplierId: String? = null,
    val status: ImportReceiptStatus? = null,
    /** Ngày dạng yyyy-MM-dd theo giờ Việt Nam. */
    val fromDate: String? = null,
    val toDate: String? = null
)

package com.pos.tax.reconciliation.domain.model.importreceipt

data class ImportReceiptDetail(
    val receipt: ImportReceipt,
    val lines: List<ImportReceiptLine>,
    val debt: ImportReceiptDebt?
)

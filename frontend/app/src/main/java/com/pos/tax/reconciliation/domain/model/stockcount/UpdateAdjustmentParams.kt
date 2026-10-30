package com.pos.tax.reconciliation.domain.model.stockcount

/** Sửa phiếu nháp: [lines] thêm hoặc đổi số đếm theo (sản phẩm, lô); [removeLines] bỏ dòng. */
data class UpdateAdjustmentParams(
    val reason: String?,
    val lines: List<CountLineParams> = emptyList(),
    val removeLines: List<LineKey> = emptyList()
)

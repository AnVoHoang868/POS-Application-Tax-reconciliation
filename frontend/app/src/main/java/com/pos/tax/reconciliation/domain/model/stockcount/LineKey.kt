package com.pos.tax.reconciliation.domain.model.stockcount

/** Khóa một dòng trong phiếu: (sản phẩm, lô). */
data class LineKey(val productId: String, val batchId: String?)

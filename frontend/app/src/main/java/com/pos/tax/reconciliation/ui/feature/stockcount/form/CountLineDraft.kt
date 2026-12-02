package com.pos.tax.reconciliation.ui.feature.stockcount.form

import com.pos.tax.reconciliation.domain.model.stockcount.LineKey
import java.math.BigDecimal

/** Một dòng đếm trong form. Cùng (sản phẩm, lô) chỉ có một dòng. */
data class CountLineDraft(
    val productId: String,
    val productName: String,
    val sku: String,
    val unit: String?,
    val trackExpiry: Boolean,
    val batchId: String?,
    val batchCode: String?,
    val quantity: BigDecimal,
    /** ISO-8601 UTC lúc đếm; null = để máy chủ lấy lúc gửi. */
    val countedAt: String?,
    /** Ảnh đại diện để nhận ra hàng; null với dòng nạp từ phiếu đã lưu (máy chủ không trả ảnh). */
    val imageUrl: String? = null
) {
    val key: LineKey get() = LineKey(productId, batchId)
}

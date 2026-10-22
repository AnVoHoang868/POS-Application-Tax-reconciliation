package com.pos.tax.reconciliation.domain.model.importreceipt

data class ImportReceiptLine(
    val lineNo: Int,
    val productId: String,
    val productName: String,
    val sku: String,
    val unit: String?,
    val quantity: Double,
    val unitPrice: Long,
    val amount: Long,
    val batchCode: String?,
    /** Hạn dùng dạng yyyy-MM-dd; chỉ có với hàng theo dõi hạn dùng. */
    val expiryDate: String?,
    /** Ảnh chính của sản phẩm (đường dẫn đầy đủ); null nếu sản phẩm chưa có ảnh. */
    val imageUrl: String? = null
)

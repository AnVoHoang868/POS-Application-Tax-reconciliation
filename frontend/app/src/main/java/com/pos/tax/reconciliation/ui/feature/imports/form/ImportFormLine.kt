package com.pos.tax.reconciliation.ui.feature.imports.form

import com.pos.tax.reconciliation.domain.model.importreceipt.ImportLineParams
import com.pos.tax.reconciliation.domain.model.product.Product

/** Một dòng hàng đang soạn trong phiếu nhập. [key] chỉ dùng để nhận diện dòng khi sửa/xóa. */
data class ImportFormLine(
    val key: String,
    val productId: String,
    val productName: String,
    val sku: String,
    /** Hàng theo dõi hạn dùng: bắt buộc nhập số lô và hạn dùng. */
    val trackExpiry: Boolean,
    val quantity: Double = 1.0,
    val unitPrice: Long = 0L,
    val batchCode: String? = null,
    /** yyyy-MM-dd */
    val expiryDate: String? = null,
    /** Ảnh chính của sản phẩm, chỉ để hiển thị. */
    val imageUrl: String? = null,
    /** Tồn hiện tại của sản phẩm, chỉ để hiển thị. */
    val stockQuantity: Double? = null,
    /** Giá bán hiện tại, để cảnh báo khi giá nhập không thấp hơn giá bán. */
    val sellingPrice: Long? = null,
    /** Giá nhập gần nhất; null nếu người dùng không có quyền xem giá nhập. */
    val lastPurchasePrice: Long? = null,
    /** Giá vốn bình quân hiện tại; null nếu không có quyền xem. */
    val averageCost: Long? = null
) {
    fun toParams() = ImportLineParams(
        productId = productId,
        quantity = quantity,
        unitPrice = unitPrice,
        batchCode = batchCode?.takeIf { trackExpiry && it.isNotBlank() },
        expiryDate = expiryDate?.takeIf { trackExpiry }
    )

    val amount: Long get() = toParams().amount

    companion object {
        fun fromProduct(key: String, product: Product) = ImportFormLine(
            key = key,
            productId = product.id,
            productName = product.name,
            sku = product.sku,
            trackExpiry = product.trackExpiry,
            imageUrl = product.primaryImageUrl,
            stockQuantity = product.stockQuantity,
            sellingPrice = product.sellingPrice,
            lastPurchasePrice = product.purchasePrice,
            averageCost = product.averageCost
        )
    }
}

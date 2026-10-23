package com.pos.tax.reconciliation.domain.model.product

/** Sản phẩm trong bộ đệm tra cứu: không có tồn kho, giá vốn hay thành phần combo. */
data class CatalogProduct(
    val id: String,
    val sku: String,
    val barcode: String?,
    val name: String,
    val unit: String?,
    val productType: ProductType,
    /** Giá niêm yết, chỉ để tạm tính; giá chốt do máy chủ tính. */
    val sellingPrice: Long,
    val trackWarranty: Boolean,
    val warrantyDays: Int,
    val trackExpiry: Boolean,
    val imageUrl: String?
)

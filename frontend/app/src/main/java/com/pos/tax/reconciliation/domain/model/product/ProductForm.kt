package com.pos.tax.reconciliation.domain.model.product

/** Nội dung biểu mẫu thêm/sửa sản phẩm. Tồn kho không có ở đây (BR-PRD-02: tồn chỉ đổi qua chứng từ). */
data class ProductForm(
    val id: String? = null,
    val sku: String? = null,
    val barcode: String? = null,
    val name: String,
    val unit: String? = null,
    val productType: ProductType = ProductType.GOODS,
    val sellingPrice: Long,
    val purchasePrice: Long = 0,
    val minStockAlert: Double = 0.0,
    val taxCategoryCode: String? = null,
    val trackWarranty: Boolean = false,
    val warrantyDays: Int = 0,
    val trackExpiry: Boolean = false,
    val categoryId: String? = null,
    val businessStatus: BusinessStatus = BusinessStatus.ON_SALE
)

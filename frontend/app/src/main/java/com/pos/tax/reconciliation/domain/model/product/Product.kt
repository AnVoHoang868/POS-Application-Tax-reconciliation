package com.pos.tax.reconciliation.domain.model.product

data class Product(
    val id: String,
    val sku: String,
    val barcode: String?,
    val name: String,
    val unit: String?,
    val productType: ProductType,
    val isInventoryTracked: Boolean,
    val sellingPrice: Long,
    val stockQuantity: Double,
    /** Chỉ có với combo: số bộ tối đa bán được theo tồn thành phần (null nếu không giới hạn). */
    val availableQuantity: Double?,
    val minStockAlert: Double,
    val taxCategoryCode: String,
    val trackWarranty: Boolean,
    val warrantyDays: Int,
    val trackExpiry: Boolean,
    val categoryId: String?,
    val businessStatus: BusinessStatus,
    val images: List<ProductImage>,
    val components: List<ComboComponent>,
    /** Chỉ có khi người xem có quyền product.write (máy chủ ẩn hẳn với người khác). */
    val purchasePrice: Long?,
    val averageCost: Long?
) {
    val primaryImageUrl: String? get() = (images.firstOrNull { it.isPrimary } ?: images.firstOrNull())?.url
    val isLowStock: Boolean get() = isInventoryTracked && minStockAlert > 0 && stockQuantity <= minStockAlert
    val sellableQuantity: Double? get() = when (productType) {
        ProductType.GOODS -> stockQuantity
        ProductType.COMBO -> availableQuantity
        ProductType.SERVICE -> null
    }
}

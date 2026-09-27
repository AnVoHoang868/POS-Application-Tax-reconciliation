package com.pos.tax.reconciliation.domain.model

data class Product(
    val productId: String,
    val storeId: String = "",
    val productCode: String = "",
    val barcode: String? = null,
    val name: String,
    val categoryId: String? = null,
    val costPrice: Long = 0L,
    val sellingPrice: Long = 0L,
    val stockQuantity: Int = 0,
    val trackWarranty: Boolean = false,
    val warrantyMonths: Int = 0,
    val imageUrl: String? = null,
    val isActive: Boolean = true
)

data class CartItem(
    val product: Product,
    val quantity: Int = 1,
    val serialNumbers: List<String> = emptyList()
) {
    val subtotal: Long
        get() = product.sellingPrice * quantity
}

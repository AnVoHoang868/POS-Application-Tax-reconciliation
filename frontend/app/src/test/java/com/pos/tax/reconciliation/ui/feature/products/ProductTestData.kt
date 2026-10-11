package com.pos.tax.reconciliation.ui.feature.products

import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductType

fun sampleProduct(
    id: String = "p1",
    name: String = "Chuột không dây",
    type: ProductType = ProductType.GOODS,
    stock: Double = 10.0,
    minStock: Double = 0.0,
    barcode: String? = "8934563",
    purchasePrice: Long? = 90_000,
    status: BusinessStatus = BusinessStatus.ON_SALE
) = Product(
    id = id,
    sku = "SP-$id",
    barcode = barcode,
    name = name,
    unit = "cái",
    productType = type,
    isInventoryTracked = type == ProductType.GOODS,
    sellingPrice = 150_000,
    stockQuantity = stock,
    availableQuantity = null,
    minStockAlert = minStock,
    taxCategoryCode = "DISTRIBUTION_GOODS",
    trackWarranty = false,
    warrantyDays = 0,
    trackExpiry = false,
    categoryId = null,
    businessStatus = status,
    images = emptyList(),
    components = emptyList(),
    purchasePrice = purchasePrice,
    averageCost = purchasePrice
)

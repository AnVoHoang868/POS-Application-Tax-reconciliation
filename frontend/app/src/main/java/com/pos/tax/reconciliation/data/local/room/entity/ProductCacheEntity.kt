package com.pos.tax.reconciliation.data.local.room.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "product_cache",
    indices = [
        Index(value = ["barcode"], unique = false),
        Index(value = ["productCode"], unique = true)
    ]
)
data class ProductCacheEntity(
    @PrimaryKey
    val productId: String,
    val storeId: String,
    val productCode: String,
    val barcode: String?,
    val name: String,
    val categoryId: String?,
    val costPrice: Long,
    val sellingPrice: Long,
    val stockQuantity: Int,
    val trackWarranty: Boolean,
    val warrantyMonths: Int,
    val imageUrl: String?,
    val isActive: Boolean,
    val lastSyncedAt: Long = System.currentTimeMillis()
)

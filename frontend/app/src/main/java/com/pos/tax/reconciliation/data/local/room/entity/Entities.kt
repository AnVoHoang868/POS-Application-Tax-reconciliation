package com.pos.tax.reconciliation.data.local.room.entity

import androidx.room.Entity
import androidx.room.ForeignKey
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
    val stockQuantity: Int, // Hiển thị số lượng khả dụng đã đồng bộ từ server
    val trackWarranty: Boolean,
    val warrantyMonths: Int,
    val imageUrl: String?,
    val isActive: Boolean,
    val lastSyncedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "draft_orders")
data class DraftOrderEntity(
    @PrimaryKey
    val draftOrderId: String,
    val storeId: String,
    val createdByUserId: String,
    val totalAmount: Long,
    val discountAmount: Long,
    val paymentAmount: Long,
    val paymentMethod: String, // CASH, VIETQR, CARD, SPLIT
    val note: String?,
    val isSynced: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "draft_order_items",
    foreignKeys = [
        ForeignKey(
            entity = DraftOrderEntity::class,
            parentColumns = ["draftOrderId"],
            childColumns = ["draftOrderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["draftOrderId"])]
)
data class DraftOrderItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val draftOrderId: String,
    val productId: String,
    val productName: String,
    val quantity: Int,
    val unitPrice: Long,
    val serialNumbers: String? // Chuỗi JSON mảng số Serial/IMEI nếu có bảo hành
)

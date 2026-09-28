package com.pos.tax.reconciliation.data.local.room.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "draft_orders")
data class DraftOrderEntity(
    @PrimaryKey
    val draftOrderId: String,
    val storeId: String,
    val createdByUserId: String,
    val totalAmount: Long,
    val discountAmount: Long,
    val paymentAmount: Long,
    val paymentMethod: String,
    val note: String?,
    val isSynced: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

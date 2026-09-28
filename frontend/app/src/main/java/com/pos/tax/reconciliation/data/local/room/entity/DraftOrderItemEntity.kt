package com.pos.tax.reconciliation.data.local.room.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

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
    val serialNumbers: String?
)

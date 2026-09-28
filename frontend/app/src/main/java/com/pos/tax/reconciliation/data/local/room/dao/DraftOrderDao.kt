package com.pos.tax.reconciliation.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderEntity
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderItemEntity

@Dao
interface DraftOrderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDraftOrder(order: DraftOrderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDraftOrderItems(items: List<DraftOrderItemEntity>)

    @Transaction
    suspend fun saveCompleteDraftOrder(order: DraftOrderEntity, items: List<DraftOrderItemEntity>) {
        insertDraftOrder(order)
        insertDraftOrderItems(items)
    }

    @Query("SELECT * FROM draft_orders WHERE isSynced = 0 ORDER BY createdAt ASC")
    suspend fun getUnsyncedOrders(): List<DraftOrderEntity>

    @Query("SELECT * FROM draft_order_items WHERE draftOrderId = :draftOrderId")
    suspend fun getItemsForDraftOrder(draftOrderId: String): List<DraftOrderItemEntity>

    @Query("UPDATE draft_orders SET isSynced = 1 WHERE draftOrderId = :draftOrderId")
    suspend fun markOrderAsSynced(draftOrderId: String)

    @Query("DELETE FROM draft_orders WHERE isSynced = 1")
    suspend fun deleteSyncedOrders()
}

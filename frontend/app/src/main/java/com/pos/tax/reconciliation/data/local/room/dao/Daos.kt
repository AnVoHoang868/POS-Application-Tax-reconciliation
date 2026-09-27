package com.pos.tax.reconciliation.data.local.room.dao

import androidx.room.*
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderEntity
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderItemEntity
import com.pos.tax.reconciliation.data.local.room.entity.ProductCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductCacheDao {
    @Query("SELECT * FROM product_cache WHERE isActive = 1 ORDER BY name ASC")
    fun getAllActiveProducts(): Flow<List<ProductCacheEntity>>

    @Query("SELECT * FROM product_cache WHERE barcode = :barcode LIMIT 1")
    suspend fun getProductByBarcode(barcode: String): ProductCacheEntity?

    @Query("SELECT * FROM product_cache WHERE name LIKE '%' || :query || '%' OR productCode LIKE '%' || :query || '%'")
    suspend fun searchProducts(query: String): List<ProductCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProducts(products: List<ProductCacheEntity>)

    @Query("DELETE FROM product_cache")
    suspend fun clearProductCache()
}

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

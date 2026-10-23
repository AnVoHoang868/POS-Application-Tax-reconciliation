package com.pos.tax.reconciliation.data.local.room

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductCacheDao {

    /** [pattern] đã gồm ký tự `%` và đã escape bằng `\`; [exact] là mã vạch khớp nguyên văn. */
    @Query(
        "SELECT * FROM product_cache WHERE storeId = :storeId AND businessStatus = 'ON_SALE' " +
            "AND (searchKey LIKE :pattern ESCAPE '\\' OR barcode = :exact) " +
            "ORDER BY name COLLATE NOCASE LIMIT :limit"
    )
    fun search(storeId: String, pattern: String, exact: String, limit: Int): Flow<List<ProductCacheEntity>>

    @Query(
        "SELECT * FROM product_cache WHERE storeId = :storeId AND businessStatus = 'ON_SALE' " +
            "ORDER BY name COLLATE NOCASE LIMIT :limit"
    )
    fun listAll(storeId: String, limit: Int): Flow<List<ProductCacheEntity>>

    @Query("SELECT * FROM product_cache WHERE storeId = :storeId AND barcode = :barcode LIMIT 1")
    suspend fun findByBarcode(storeId: String, barcode: String): ProductCacheEntity?

    @Query("SELECT * FROM product_cache WHERE storeId = :storeId AND productId = :productId LIMIT 1")
    suspend fun findById(storeId: String, productId: String): ProductCacheEntity?

    @Query("SELECT COUNT(*) FROM product_cache WHERE storeId = :storeId")
    suspend fun count(storeId: String): Int

    @Upsert
    suspend fun upsertAll(items: List<ProductCacheEntity>)

    @Query("DELETE FROM product_cache WHERE productId IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM product_cache WHERE storeId != :storeId")
    suspend fun deleteOtherStores(storeId: String)

    @Query("DELETE FROM product_cache")
    suspend fun clearAll()
}

package com.pos.tax.reconciliation.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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

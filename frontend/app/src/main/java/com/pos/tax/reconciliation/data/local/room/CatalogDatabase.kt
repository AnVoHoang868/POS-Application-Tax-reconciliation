package com.pos.tax.reconciliation.data.local.room

import androidx.room.Database
import androidx.room.RoomDatabase

/** Chỉ là bộ đệm: đổi lược đồ thì xóa và tải lại (`fallbackToDestructiveMigration`). */
@Database(entities = [ProductCacheEntity::class], version = 1, exportSchema = false)
abstract class CatalogDatabase : RoomDatabase() {
    abstract fun productCacheDao(): ProductCacheDao
}

package com.pos.tax.reconciliation.data.local.room

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pos.tax.reconciliation.data.local.room.dao.DraftOrderDao
import com.pos.tax.reconciliation.data.local.room.dao.ProductCacheDao
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderEntity
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderItemEntity
import com.pos.tax.reconciliation.data.local.room.entity.ProductCacheEntity

@Database(
    entities = [
        ProductCacheEntity::class,
        DraftOrderEntity::class,
        DraftOrderItemEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class PosAppDatabase : RoomDatabase() {
    abstract fun productCacheDao(): ProductCacheDao
    abstract fun draftOrderDao(): DraftOrderDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE product_cache ADD COLUMN trackWarranty INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE product_cache ADD COLUMN warrantyMonths INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}

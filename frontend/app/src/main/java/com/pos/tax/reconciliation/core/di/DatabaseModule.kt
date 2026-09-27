package com.pos.tax.reconciliation.core.di

import android.content.Context
import androidx.room.Room
import com.pos.tax.reconciliation.data.local.room.PosAppDatabase
import com.pos.tax.reconciliation.data.local.room.dao.DraftOrderDao
import com.pos.tax.reconciliation.data.local.room.dao.ProductCacheDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PosAppDatabase {
        return Room.databaseBuilder(
            context,
            PosAppDatabase::class.java,
            "pos_tax_reconciliation.db"
        )
        .addMigrations(PosAppDatabase.MIGRATION_1_2)
        .fallbackToDestructiveMigrationOnDowngrade()
        .build()
    }

    @Provides
    fun provideProductCacheDao(database: PosAppDatabase): ProductCacheDao =
        database.productCacheDao()

    @Provides
    fun provideDraftOrderDao(database: PosAppDatabase): DraftOrderDao =
        database.draftOrderDao()
}

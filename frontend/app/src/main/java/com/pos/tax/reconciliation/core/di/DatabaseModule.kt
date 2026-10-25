package com.pos.tax.reconciliation.core.di

import android.content.Context
import androidx.room.Room
import com.pos.tax.reconciliation.data.local.room.CatalogDatabase
import com.pos.tax.reconciliation.data.local.room.ProductCacheDao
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
    fun provideCatalogDatabase(@ApplicationContext context: Context): CatalogDatabase =
        Room.databaseBuilder(context, CatalogDatabase::class.java, "catalog_cache.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideProductCacheDao(database: CatalogDatabase): ProductCacheDao = database.productCacheDao()
}

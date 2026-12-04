package com.pos.tax.reconciliation.core.di

import android.content.Context
import androidx.room.Room
import com.pos.tax.reconciliation.data.local.room.CatalogDatabase
import com.pos.tax.reconciliation.data.local.room.ProductCacheDao
import com.pos.tax.reconciliation.data.local.room.chat.AiChatDao
import com.pos.tax.reconciliation.data.local.room.chat.ChatDatabase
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

    /** No destructive fallback: this holds the user's own chat history, so a schema change needs a real migration. */
    @Provides
    @Singleton
    fun provideChatDatabase(@ApplicationContext context: Context): ChatDatabase =
        Room.databaseBuilder(context, ChatDatabase::class.java, "ai_chat.db").build()

    @Provides
    fun provideAiChatDao(database: ChatDatabase): AiChatDao = database.aiChatDao()
}

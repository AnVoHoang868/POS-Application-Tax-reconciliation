package com.pos.tax.reconciliation.data.local.room.chat

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Saved AI chats, kept only on this phone. A separate database from the catalog cache because that one is wiped on
 * every schema change, which would erase the user's history.
 */
@Database(entities = [AiConversationEntity::class, AiMessageEntity::class], version = 1, exportSchema = false)
abstract class ChatDatabase : RoomDatabase() {
    abstract fun aiChatDao(): AiChatDao
}

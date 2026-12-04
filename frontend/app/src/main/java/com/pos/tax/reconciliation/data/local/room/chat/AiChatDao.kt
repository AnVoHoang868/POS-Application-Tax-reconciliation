package com.pos.tax.reconciliation.data.local.room.chat

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AiChatDao {

    @Query("SELECT * FROM ai_conversation WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeConversations(ownerId: String): Flow<List<AiConversationEntity>>

    @Query("SELECT * FROM ai_message WHERE conversationId = :conversationId ORDER BY seq")
    suspend fun messages(conversationId: String): List<AiMessageEntity>

    @Query("SELECT COUNT(*) FROM ai_conversation WHERE id = :id AND ownerId = :ownerId")
    suspend fun owns(id: String, ownerId: String): Int

    @Insert
    suspend fun insertConversation(conversation: AiConversationEntity)

    @Insert
    suspend fun insertMessages(messages: List<AiMessageEntity>)

    @Query("UPDATE ai_conversation SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: String, updatedAt: Long)

    @Query("UPDATE ai_conversation SET title = :title WHERE id = :id AND ownerId = :ownerId")
    suspend fun rename(id: String, ownerId: String, title: String)

    @Query("DELETE FROM ai_conversation WHERE id = :id AND ownerId = :ownerId")
    suspend fun delete(id: String, ownerId: String)

    /** Saves one finished question/answer pair; creates the conversation first when [conversation] is given. */
    @Transaction
    suspend fun appendTurn(conversation: AiConversationEntity?, conversationId: String, pair: List<AiMessageEntity>, now: Long) {
        if (conversation != null) insertConversation(conversation)
        insertMessages(pair)
        touch(conversationId, now)
    }
}

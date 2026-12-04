package com.pos.tax.reconciliation.data.local.room.chat

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One saved AI chat. Scoped by [ownerId] so accounts that share a phone never see each other's chats. */
@Entity(tableName = "ai_conversation", indices = [Index("ownerId", "updatedAt")])
data class AiConversationEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long
)

/** One message of a saved chat, in insertion order ([seq]). [citationsJson] is null for user messages. */
@Entity(
    tableName = "ai_message",
    foreignKeys = [ForeignKey(
        entity = AiConversationEntity::class,
        parentColumns = ["id"],
        childColumns = ["conversationId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("conversationId")]
)
data class AiMessageEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val conversationId: String,
    val role: String,
    val text: String,
    val citationsJson: String?,
    val createdAt: Long
)

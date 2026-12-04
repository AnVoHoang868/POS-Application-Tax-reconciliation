package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiConversationSummary
import com.pos.tax.reconciliation.domain.model.ai.AiStoredMessage
import kotlinx.coroutines.flow.Flow

/** Chat history kept on this phone only (the server never stores chat content). Always scoped to the signed-in user. */
interface AiConversationRepository {
    /** Chats of the signed-in user, newest first; empty while signed out. */
    fun observe(): Flow<List<AiConversationSummary>>

    suspend fun load(id: String): List<AiStoredMessage>

    /**
     * Saves one finished question/answer pair. [conversationId] null starts a new chat titled after [question].
     * Returns the chat id, or null when nobody is signed in (nothing is saved).
     */
    suspend fun appendTurn(conversationId: String?, question: String, answer: AiAnswer): String?

    suspend fun rename(id: String, title: String)

    suspend fun delete(id: String)
}

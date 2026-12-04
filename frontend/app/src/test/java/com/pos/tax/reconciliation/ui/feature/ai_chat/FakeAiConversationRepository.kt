package com.pos.tax.reconciliation.ui.feature.ai_chat

import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiConversationSummary
import com.pos.tax.reconciliation.domain.model.ai.AiRole
import com.pos.tax.reconciliation.domain.model.ai.AiStoredMessage
import com.pos.tax.reconciliation.domain.repository.AiConversationRepository
import com.pos.tax.reconciliation.domain.usecase.ai.DeleteAiConversationUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.LoadAiConversationUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.ObserveAiConversationsUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.RenameAiConversationUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.SaveAiTurnUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory stand-in for the Room-backed chat history, so ViewModel tests need no database. */
class FakeAiConversationRepository : AiConversationRepository {
    private val summaries = MutableStateFlow<List<AiConversationSummary>>(emptyList())
    val messages = mutableMapOf<String, MutableList<AiStoredMessage>>()
    var failSaving = false
    private var counter = 0

    override fun observe(): Flow<List<AiConversationSummary>> = summaries

    override suspend fun load(id: String): List<AiStoredMessage> = messages[id].orEmpty()

    override suspend fun appendTurn(conversationId: String?, question: String, answer: AiAnswer): String? {
        if (failSaving) error("disk full")
        val id = conversationId?.takeIf { it in messages } ?: "c${++counter}"
        val list = messages.getOrPut(id) { mutableListOf() }
        list += AiStoredMessage(AiRole.USER, question, emptyList())
        list += AiStoredMessage(AiRole.ASSISTANT, answer.answer, answer.citations)
        val title = summaries.value.firstOrNull { it.id == id }?.title ?: question
        summaries.value = listOf(AiConversationSummary(id, title, counter.toLong())) + summaries.value.filterNot { it.id == id }
        return id
    }

    override suspend fun rename(id: String, title: String) {
        summaries.value = summaries.value.map { if (it.id == id) it.copy(title = title.trim()) else it }
    }

    override suspend fun delete(id: String) {
        messages.remove(id)
        summaries.value = summaries.value.filterNot { it.id == id }
    }

    fun observeUseCase() = ObserveAiConversationsUseCase(this)
    fun loadUseCase() = LoadAiConversationUseCase(this)
    fun saveUseCase() = SaveAiTurnUseCase(this)
    fun renameUseCase() = RenameAiConversationUseCase(this)
    fun deleteUseCase() = DeleteAiConversationUseCase(this)
}

package com.pos.tax.reconciliation.domain.usecase.ai

import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiConversationSummary
import com.pos.tax.reconciliation.domain.model.ai.AiStoredMessage
import com.pos.tax.reconciliation.domain.repository.AiConversationRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class ObserveAiConversationsUseCase @Inject constructor(private val repository: AiConversationRepository) {
    operator fun invoke(): Flow<List<AiConversationSummary>> = repository.observe()
}

class LoadAiConversationUseCase @Inject constructor(private val repository: AiConversationRepository) {
    suspend operator fun invoke(id: String): List<AiStoredMessage> = repository.load(id)
}

class SaveAiTurnUseCase @Inject constructor(private val repository: AiConversationRepository) {
    suspend operator fun invoke(conversationId: String?, question: String, answer: AiAnswer): String? =
        repository.appendTurn(conversationId, question, answer)
}

class RenameAiConversationUseCase @Inject constructor(private val repository: AiConversationRepository) {
    suspend operator fun invoke(id: String, title: String) = repository.rename(id, title)
}

class DeleteAiConversationUseCase @Inject constructor(private val repository: AiConversationRepository) {
    suspend operator fun invoke(id: String) = repository.delete(id)
}

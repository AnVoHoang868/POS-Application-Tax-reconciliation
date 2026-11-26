package com.pos.tax.reconciliation.domain.usecase.ai

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiTurn
import com.pos.tax.reconciliation.domain.model.ai.AiUsage
import com.pos.tax.reconciliation.domain.repository.AiRepository
import javax.inject.Inject

class AskAiUseCase @Inject constructor(private val repository: AiRepository) {
    suspend operator fun invoke(message: String, history: List<AiTurn>): AppResult<AiAnswer> =
        repository.chat(message, history)
}

class GetAiUsageUseCase @Inject constructor(private val repository: AiRepository) {
    suspend operator fun invoke(): AppResult<AiUsage> = repository.usage()
}

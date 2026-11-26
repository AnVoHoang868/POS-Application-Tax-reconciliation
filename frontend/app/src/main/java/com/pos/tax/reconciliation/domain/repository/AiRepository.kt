package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiTurn
import com.pos.tax.reconciliation.domain.model.ai.AiUsage

interface AiRepository {
    /** [history] holds earlier finished turns, oldest first; the server uses only the most recent ones. */
    suspend fun chat(message: String, history: List<AiTurn>): AppResult<AiAnswer>
    suspend fun usage(): AppResult<AiUsage>
}

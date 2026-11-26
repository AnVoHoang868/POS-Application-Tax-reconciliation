package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.AiApiService
import com.pos.tax.reconciliation.data.remote.dto.ai.ChatRequestDto
import com.pos.tax.reconciliation.data.remote.dto.ai.toDto
import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiTurn
import com.pos.tax.reconciliation.domain.model.ai.AiUsage
import com.pos.tax.reconciliation.domain.repository.AiRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiRepositoryImpl @Inject constructor(
    private val api: AiApiService
) : AiRepository {

    override suspend fun chat(message: String, history: List<AiTurn>): AppResult<AiAnswer> =
        safeApiCall { api.chat(ChatRequestDto(message, history.map { it.toDto() })) }.map { it.toDomain() }

    override suspend fun usage(): AppResult<AiUsage> =
        safeApiCall { api.usage() }.map { it.toDomain() }
}

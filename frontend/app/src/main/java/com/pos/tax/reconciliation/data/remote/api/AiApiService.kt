package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.network.LongTimeout
import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.ai.AiUsageDto
import com.pos.tax.reconciliation.data.remote.dto.ai.ChatRequestDto
import com.pos.tax.reconciliation.data.remote.dto.ai.ChatResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/** M13 AI assistant (backend `/api/v1/ai`). */
interface AiApiService {

    /** One question can take about 60 seconds (two model calls), so the read timeout is longer than the default. */
    @LongTimeout(readSeconds = 90)
    @POST("ai/chat")
    suspend fun chat(@Body body: ChatRequestDto): Response<ApiEnvelope<ChatResponseDto>>

    @GET("ai/usage")
    suspend fun usage(): Response<ApiEnvelope<AiUsageDto>>
}

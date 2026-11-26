package com.pos.tax.reconciliation.data.remote.dto.ai

import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiCitation
import com.pos.tax.reconciliation.domain.model.ai.AiTurn
import com.pos.tax.reconciliation.domain.model.ai.AiUsage
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Chat content (questions, answers) must never be logged. */
@JsonClass(generateAdapter = true)
data class ChatTurnDto(
    @Json(name = "role") val role: String,
    @Json(name = "content") val content: String
)

@JsonClass(generateAdapter = true)
data class ChatRequestDto(
    @Json(name = "message") val message: String,
    @Json(name = "history") val history: List<ChatTurnDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AiUsageDto(
    @Json(name = "period") val period: String = "",
    @Json(name = "used") val used: Int = 0,
    @Json(name = "limit") val limit: Int = 0
) {
    fun toDomain() = AiUsage(period = period, used = used, limit = limit)
}

@JsonClass(generateAdapter = true)
data class CitationDto(
    @Json(name = "n") val n: Int = 0,
    @Json(name = "doc_number") val docNumber: String = "",
    @Json(name = "doc_title") val docTitle: String = "",
    @Json(name = "article") val article: String = "",
    @Json(name = "clause") val clause: String? = null,
    @Json(name = "amended_by") val amendedBy: String? = null
) {
    fun toDomain() = AiCitation(
        n = n, docNumber = docNumber, docTitle = docTitle, article = article,
        clause = clause?.takeIf { it.isNotBlank() },
        amendedBy = amendedBy?.takeIf { it.isNotBlank() }
    )
}

@JsonClass(generateAdapter = true)
data class ChatResponseDto(
    @Json(name = "answer") val answer: String = "",
    @Json(name = "tools_used") val toolsUsed: List<String> = emptyList(),
    @Json(name = "citations") val citations: List<CitationDto> = emptyList(),
    @Json(name = "usage") val usage: AiUsageDto = AiUsageDto()
) {
    fun toDomain() = AiAnswer(
        answer = answer, toolsUsed = toolsUsed,
        citations = citations.map { it.toDomain() }, usage = usage.toDomain()
    )
}

fun AiTurn.toDto() = ChatTurnDto(role = role.wire, content = content)

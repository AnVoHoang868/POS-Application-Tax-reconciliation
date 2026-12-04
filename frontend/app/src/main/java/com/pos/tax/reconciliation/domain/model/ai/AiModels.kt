package com.pos.tax.reconciliation.domain.model.ai

/** Who said a turn of the conversation (wire values are `user` and `assistant`). */
enum class AiRole(val wire: String) { USER("user"), ASSISTANT("assistant") }

/** One finished turn sent back to the server as `history`. Kept in memory only. */
data class AiTurn(val role: AiRole, val content: String)

/** A legal source behind an answer. [n] matches the `[n]` marker in the answer text. */
data class AiCitation(
    val n: Int,
    val docNumber: String,
    val docTitle: String,
    val article: String,
    val clause: String?,
    val amendedBy: String?
)

/** Monthly quota in Vietnam time; [period] looks like `2026-10`. */
data class AiUsage(val period: String, val used: Int, val limit: Int) {
    val remaining: Int get() = (limit - used).coerceAtLeast(0)
    val exhausted: Boolean get() = limit > 0 && used >= limit
}

data class AiAnswer(
    val answer: String,
    val toolsUsed: List<String>,
    val citations: List<AiCitation>,
    val usage: AiUsage
)

/** Server error codes of M13. */
object AiErrorCode {
    const val MESSAGE_TOO_LONG = "AI_MESSAGE_TOO_LONG"
    const val QUOTA_EXCEEDED = "QUOTA_EXCEEDED"
    const val UNAVAILABLE = "AI_UNAVAILABLE"
}

/** Limits agreed with the backend (`schemas.py`, `AI_MAX_MESSAGE_CHARS`). */
object AiLimits {
    const val MESSAGE_MAX_CHARS = 1000
    const val HISTORY_MAX_TURNS = 50
    const val TURN_MAX_CHARS = 4000
    /** The character counter appears once the remaining room drops below this. */
    const val COUNTER_THRESHOLD = 100
}

/** A saved chat as listed in the history. [updatedAt] is epoch millis of the last answer. */
data class AiConversationSummary(val id: String, val title: String, val updatedAt: Long)

/** One saved message; [citations] is empty for user messages. */
data class AiStoredMessage(val role: AiRole, val text: String, val citations: List<AiCitation>)

/** History title limits. */
object AiConversationLimits {
    const val TITLE_MAX_CHARS = 60
}

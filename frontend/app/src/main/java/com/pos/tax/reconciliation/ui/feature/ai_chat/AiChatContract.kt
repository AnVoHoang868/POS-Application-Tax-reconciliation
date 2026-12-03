package com.pos.tax.reconciliation.ui.feature.ai_chat

import com.pos.tax.reconciliation.domain.model.ai.AiCitation
import com.pos.tax.reconciliation.domain.model.ai.AiConversationLimits
import com.pos.tax.reconciliation.domain.model.ai.AiConversationSummary
import com.pos.tax.reconciliation.domain.model.ai.AiLimits
import com.pos.tax.reconciliation.domain.model.ai.AiUsage

/** Why a question failed. Busy (503) and Timeout never charge a turn; all but Generic say what happened. */
enum class AiErrorKind { Busy, Timeout, Network, Generic }

/** One row of the conversation. [id] is a local counter used as the list key; it never leaves the app. */
sealed interface ChatItem {
    val id: Long

    data class User(override val id: Long, val text: String) : ChatItem
    data class Assistant(override val id: Long, val text: String, val citations: List<AiCitation>) : ChatItem

    /** [question] is the text to send again by the Retry button. */
    data class Error(override val id: Long, val kind: AiErrorKind, val question: String) : ChatItem
}

/**
 * M13 chat screen. Finished question/answer pairs are saved on this phone (never on the server) so a chat can be
 * reopened and continued; nothing is logged.
 */
data class AiChatUiState(
    /** Permission flags are loaded; before that the screen shows nothing so it never flashes "no permission". */
    val permissionsLoaded: Boolean = false,
    val canUse: Boolean = false,
    val isOnline: Boolean = true,
    val input: String = "",
    val items: List<ChatItem> = emptyList(),
    /** A question is in flight. Set before the coroutine starts, so a double tap sends one request. */
    val isAnswering: Boolean = false,
    /** Null while unknown or when loading it failed (the subtitle is then hidden). */
    val usage: AiUsage? = null,
    /** The server said the message is too long (backup of the client check); cleared when the user types. */
    val serverTooLong: Boolean = false,
    /** Saved chat being shown; null for a new chat that has no answer yet (nothing is saved before the first answer). */
    val conversationId: String? = null,
    val showHistory: Boolean = false,
    val conversations: List<AiConversationSummary> = emptyList(),
    val isOpeningConversation: Boolean = false,
    val renameTarget: AiConversationSummary? = null,
    val renameText: String = "",
    val deleteTarget: AiConversationSummary? = null
) {
    /** Switching chat is blocked while a question is in flight or a chat is loading (history would mix). */
    val canSwitchChat: Boolean get() = !isAnswering && !isOpeningConversation

    val canConfirmRename: Boolean
        get() = renameText.isNotBlank() && renameText.length <= AiConversationLimits.TITLE_MAX_CHARS
    val noPermission: Boolean get() = permissionsLoaded && !canUse
    val quotaExhausted: Boolean get() = usage?.exhausted == true
    val inputLength: Int get() = input.length
    val isTooLong: Boolean get() = inputLength > AiLimits.MESSAGE_MAX_CHARS
    val showCounter: Boolean get() = AiLimits.MESSAGE_MAX_CHARS - inputLength < AiLimits.COUNTER_THRESHOLD

    /** The input box accepts typing unless the monthly quota is used up. */
    val inputEnabled: Boolean get() = canUse && !quotaExhausted

    /** Whether any question can start now (used for suggestions and Retry too). */
    val canAsk: Boolean get() = canUse && isOnline && !isAnswering && !quotaExhausted

    val canSend: Boolean get() = canAsk && input.isNotBlank() && !isTooLong
    val showSuggestions: Boolean get() = items.isEmpty() && !isAnswering
}

sealed interface AiChatUiEvent {
    data object OnScreenResumed : AiChatUiEvent
    data class OnConnectivityChanged(val online: Boolean) : AiChatUiEvent
    data class OnInputChanged(val text: String) : AiChatUiEvent
    data object OnSend : AiChatUiEvent
    data class OnSuggestion(val text: String) : AiChatUiEvent
    data class OnRetry(val itemId: Long) : AiChatUiEvent

    data object OnHistoryClick : AiChatUiEvent
    data object OnHistoryDismiss : AiChatUiEvent
    data object OnNewChat : AiChatUiEvent
    data class OnOpenConversation(val id: String) : AiChatUiEvent
    data class OnRenameClick(val conversation: AiConversationSummary) : AiChatUiEvent
    data class OnRenameTextChanged(val text: String) : AiChatUiEvent
    data object OnRenameConfirm : AiChatUiEvent
    data object OnRenameDismiss : AiChatUiEvent
    data class OnDeleteClick(val conversation: AiConversationSummary) : AiChatUiEvent
    data object OnDeleteConfirm : AiChatUiEvent
    data object OnDeleteDismiss : AiChatUiEvent
}

sealed interface AiChatUiEffect {
    /** A new row was added: scroll the list to the newest message. */
    data object ScrollToBottom : AiChatUiEffect
}

/** Month and year of an usage period such as `2026-10`, or null when the text is not in that shape. */
fun parseUsagePeriod(period: String): Pair<Int, Int>? {
    val parts = period.split('-')
    if (parts.size != 2) return null
    val year = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    return if (month in 1..12) month to year else null
}

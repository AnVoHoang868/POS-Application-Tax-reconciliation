package com.pos.tax.reconciliation.ui.feature.ai_chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiErrorCode
import com.pos.tax.reconciliation.domain.model.ai.AiLimits
import com.pos.tax.reconciliation.domain.model.ai.AiRole
import com.pos.tax.reconciliation.domain.model.ai.AiTurn
import com.pos.tax.reconciliation.domain.model.ai.AiUsage
import com.pos.tax.reconciliation.domain.model.ai.AiConversationLimits
import com.pos.tax.reconciliation.domain.usecase.ai.AskAiUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.DeleteAiConversationUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.LoadAiConversationUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.ObserveAiConversationsUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.RenameAiConversationUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.SaveAiTurnUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.GetAiUsageUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M13 AI chat. Asking needs the network. The history sent to the server is the finished turns before the new question
 * (max [AiLimits.HISTORY_MAX_TURNS]). Each finished pair is also saved on this phone so the chat can be reopened and
 * continued from the history list; the server never stores chat content and nothing is logged.
 */
@HiltViewModel
class AiChatViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val askAi: AskAiUseCase,
    private val getUsage: GetAiUsageUseCase,
    private val observeConversations: ObserveAiConversationsUseCase,
    private val loadConversation: LoadAiConversationUseCase,
    private val saveTurn: SaveAiTurnUseCase,
    private val renameConversation: RenameAiConversationUseCase,
    private val deleteConversation: DeleteAiConversationUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiChatUiState())
    val uiState: StateFlow<AiChatUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<AiChatUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    /** Finished turns, oldest first, always in user/assistant pairs. Not part of the UI state. */
    private val history = ArrayDeque<AiTurn>()

    /** Set synchronously before a request starts (the UI state update alone is not an atomic guard). */
    private var sending = false
    private var nextId = 0L

    init {
        viewModelScope.launch {
            combine(permissionChecker.loaded, permissionChecker.permissions) { loaded, flags -> loaded to (Permissions.AI_USE in flags) }
                .collect { (loaded, canUse) -> _uiState.update { it.copy(permissionsLoaded = loaded, canUse = canUse) } }
        }
        viewModelScope.launch {
            observeConversations().collect { list -> _uiState.update { it.copy(conversations = list) } }
        }
    }

    fun onEvent(event: AiChatUiEvent) {
        when (event) {
            AiChatUiEvent.OnScreenResumed -> loadUsage()
            is AiChatUiEvent.OnConnectivityChanged -> onConnectivity(event.online)
            is AiChatUiEvent.OnInputChanged -> _uiState.update { it.copy(input = event.text, serverTooLong = false) }
            AiChatUiEvent.OnSend -> ask(_uiState.value.input, fromInput = true, appendUser = true)
            is AiChatUiEvent.OnSuggestion -> ask(event.text, fromInput = false, appendUser = true)
            is AiChatUiEvent.OnRetry -> retry(event.itemId)
            AiChatUiEvent.OnHistoryClick -> _uiState.update { it.copy(showHistory = true) }
            AiChatUiEvent.OnHistoryDismiss -> _uiState.update { it.copy(showHistory = false) }
            AiChatUiEvent.OnNewChat -> startNewChat()
            is AiChatUiEvent.OnOpenConversation -> openConversation(event.id)
            is AiChatUiEvent.OnRenameClick ->
                _uiState.update { it.copy(renameTarget = event.conversation, renameText = event.conversation.title) }
            is AiChatUiEvent.OnRenameTextChanged ->
                _uiState.update { it.copy(renameText = event.text.take(AiConversationLimits.TITLE_MAX_CHARS)) }
            AiChatUiEvent.OnRenameConfirm -> confirmRename()
            AiChatUiEvent.OnRenameDismiss -> _uiState.update { it.copy(renameTarget = null, renameText = "") }
            is AiChatUiEvent.OnDeleteClick -> _uiState.update { it.copy(deleteTarget = event.conversation) }
            AiChatUiEvent.OnDeleteConfirm -> confirmDelete()
            AiChatUiEvent.OnDeleteDismiss -> _uiState.update { it.copy(deleteTarget = null) }
        }
    }

    /** Back to the welcome screen with an empty history. Ignored while a question is in flight. */
    private fun startNewChat() {
        if (sending) return
        resetConversation()
        _uiState.update { it.copy(showHistory = false) }
    }

    private fun resetConversation() {
        history.clear()
        _uiState.update { it.copy(conversationId = null, items = emptyList(), input = "", serverTooLong = false) }
    }

    private fun openConversation(id: String) {
        if (sending || _uiState.value.isOpeningConversation) return
        if (id == _uiState.value.conversationId) {
            _uiState.update { it.copy(showHistory = false) }
            return
        }
        _uiState.update { it.copy(isOpeningConversation = true) }
        viewModelScope.launch {
            val saved = runCatching { loadConversation(id) }.getOrDefault(emptyList())
            if (saved.isEmpty()) {
                // Deleted meanwhile or unreadable: stay where we are.
                _uiState.update { it.copy(isOpeningConversation = false, showHistory = false) }
                return@launch
            }
            history.clear()
            // Only the latest turns go back to the server; the whole chat stays readable on screen.
            saved.takeLast(AiLimits.HISTORY_MAX_TURNS).forEach { history.addLast(AiTurn(it.role, it.text)) }
            val rows = saved.map {
                when (it.role) {
                    AiRole.USER -> ChatItem.User(nextId++, it.text)
                    AiRole.ASSISTANT -> ChatItem.Assistant(nextId++, it.text, it.citations)
                }
            }
            _uiState.update {
                it.copy(
                    conversationId = id, items = rows, input = "", serverTooLong = false,
                    isOpeningConversation = false, showHistory = false
                )
            }
            scrollToBottom()
        }
    }

    private fun confirmRename() {
        val s = _uiState.value
        val target = s.renameTarget ?: return
        if (!s.canConfirmRename) return
        _uiState.update { it.copy(renameTarget = null, renameText = "") }
        viewModelScope.launch { runCatching { renameConversation(target.id, s.renameText) } }
    }

    private fun confirmDelete() {
        val target = _uiState.value.deleteTarget ?: return
        _uiState.update { it.copy(deleteTarget = null) }
        viewModelScope.launch {
            runCatching { deleteConversation(target.id) }
            // Deleting the chat that is open returns to a new chat instead of leaving an unsaved ghost on screen.
            if (target.id == _uiState.value.conversationId && !sending) resetConversation()
        }
    }

    private fun onConnectivity(online: Boolean) {
        val was = _uiState.value.isOnline
        _uiState.update { it.copy(isOnline = online) }
        if (online && !was) loadUsage()
    }

    /** A failed load only hides the subtitle; it never blocks the chat. */
    private fun loadUsage() {
        val s = _uiState.value
        if (!s.canUse || !s.isOnline) return
        viewModelScope.launch {
            when (val result = getUsage()) {
                is AppResult.Success -> _uiState.update { it.copy(usage = result.data) }
                // Keep the last known usage (or none); the chat stays usable.
                is AppResult.Failure, AppResult.Loading -> Unit
            }
        }
    }

    private fun retry(itemId: Long) {
        val item = _uiState.value.items.firstOrNull { it.id == itemId } as? ChatItem.Error ?: return
        if (!_uiState.value.canAsk) return
        // The user bubble is already on screen; only the error row goes away.
        ask(item.question, fromInput = false, appendUser = false, replaceItemId = itemId)
    }

    private fun ask(raw: String, fromInput: Boolean, appendUser: Boolean, replaceItemId: Long? = null) {
        if (sending) return
        val text = raw.trim()
        if (text.isEmpty() || text.length > AiLimits.MESSAGE_MAX_CHARS) return
        if (!_uiState.value.canAsk) return
        sending = true
        val userItem = if (appendUser) ChatItem.User(nextId++, text) else null
        val sentHistory = history.map { it.copy(content = it.content.take(AiLimits.TURN_MAX_CHARS)) }
        _uiState.update { s ->
            s.copy(
                items = s.items.filterNot { it.id == replaceItemId } + listOfNotNull(userItem),
                input = if (fromInput) "" else s.input,
                isAnswering = true,
                serverTooLong = false
            )
        }
        scrollToBottom()
        viewModelScope.launch {
            try {
                when (val result = askAi(text, sentHistory)) {
                    is AppResult.Success -> onAnswer(text, result.data)
                    is AppResult.Failure -> onFailure(text, result.error, userItem?.id, fromInput)
                    AppResult.Loading -> Unit
                }
            } finally {
                sending = false
                _uiState.update { it.copy(isAnswering = false) }
            }
        }
    }

    private suspend fun onAnswer(question: String, answer: AiAnswer) {
        history.addLast(AiTurn(AiRole.USER, question))
        history.addLast(AiTurn(AiRole.ASSISTANT, answer.answer))
        // Drop the oldest pair first so the history always starts with a user turn.
        while (history.size > AiLimits.HISTORY_MAX_TURNS) {
            history.removeFirst()
            history.removeFirst()
        }
        _uiState.update {
            it.copy(items = it.items + ChatItem.Assistant(nextId++, answer.answer, answer.citations), usage = answer.usage)
        }
        scrollToBottom()
        // Saved before the request ends (sending is still true), so the next question always sees the chat id.
        // A storage failure must not break the chat: the answer is already on screen.
        runCatching { saveTurn(_uiState.value.conversationId, question, answer) }.getOrNull()
            ?.let { id -> _uiState.update { it.copy(conversationId = id) } }
    }

    private fun onFailure(question: String, error: AppError, userItemId: Long?, fromInput: Boolean) {
        val api = error as? AppError.Api
        when {
            api?.code == AiErrorCode.QUOTA_EXCEEDED -> {
                // The question was not answered: take its bubble back and keep the text, the input is locked until the period ends.
                _uiState.update {
                    it.copy(
                        items = it.items.filterNot { item -> item.id == userItemId },
                        input = if (fromInput) question else it.input,
                        usage = quotaUsage(api, it.usage)
                    )
                }
            }
            api?.code == AiErrorCode.MESSAGE_TOO_LONG -> _uiState.update {
                it.copy(
                    items = it.items.filterNot { item -> item.id == userItemId },
                    input = if (fromInput) question else it.input,
                    serverTooLong = true
                )
            }
            else -> {
                val kind = when {
                    api?.code == AiErrorCode.UNAVAILABLE -> AiErrorKind.Busy
                    error is AppError.Network && error.isTimeout -> AiErrorKind.Timeout
                    error is AppError.Network -> AiErrorKind.Network
                    else -> AiErrorKind.Generic
                }
                _uiState.update { it.copy(items = it.items + ChatItem.Error(nextId++, kind, question)) }
                scrollToBottom()
            }
        }
    }

    /** Usage from the 403 details (`limit`, `usage`); falls back to the last known value. */
    private fun quotaUsage(api: AppError.Api, previous: AiUsage?): AiUsage? {
        val limit = (api.details?.get("limit") as? Number)?.toInt() ?: previous?.limit ?: return previous
        val used = (api.details?.get("usage") as? Number)?.toInt() ?: limit
        return AiUsage(period = previous?.period.orEmpty(), used = maxOf(used, limit), limit = limit)
    }

    private fun scrollToBottom() {
        _uiEffect.trySend(AiChatUiEffect.ScrollToBottom)
    }
}

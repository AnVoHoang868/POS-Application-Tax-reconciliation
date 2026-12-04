package com.pos.tax.reconciliation.ui.feature.ai_chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.ai.AiConversationLimits
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.AiHistorySheet
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.AssistantBubble
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.ChatInputBar
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.ErrorBubble
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.QuotaCard
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.SuggestionChips
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.TypingBubble
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.UserBubble
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.WelcomeCard
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M13: chat with the AI assistant. Collects state, scrolls to the newest message, navigates back. */
@Composable
fun AiChatScreen(
    onNavigateBack: () -> Unit,
    viewModel: AiChatViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val listState = rememberLazyListState()

    LaunchedEffect(online) { viewModel.onEvent(AiChatUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(AiChatUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                AiChatUiEffect.ScrollToBottom -> {
                    // Wait one frame so the new row is laid out before scrolling to it.
                    withFrameNanos { }
                    val last = listState.layoutInfo.totalItemsCount - 1
                    if (last >= 0) listState.animateScrollToItem(last)
                }
            }
        }
    }

    AiChatContent(uiState, listState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun AiChatContent(
    uiState: AiChatUiState,
    listState: LazyListState,
    onEvent: (AiChatUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AiChatOverlays(uiState, onEvent)
    val subtitle = uiState.usage?.takeIf { it.limit > 0 }?.let { stringResource(R.string.m13_ai_subtitle_remaining, it.remaining, it.limit) }
    AppScreenScaffold(
        drawBehindStatusBar = true,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m13_ai_title),
                    subtitle = subtitle,
                    onBack = onNavigateBack,
                    trailingSlots = 2,
                    trailing = {
                        Row {
                            IconButton(onClick = { onEvent(AiChatUiEvent.OnNewChat) }, enabled = uiState.canSwitchChat) {
                                Icon(Icons.Default.AddComment, contentDescription = stringResource(R.string.m13_ai_new_chat_cd), tint = AppWhite)
                            }
                            IconButton(onClick = { onEvent(AiChatUiEvent.OnHistoryClick) }) {
                                Icon(Icons.Default.History, contentDescription = stringResource(R.string.m13_ai_history_cd), tint = AppWhite)
                            }
                        }
                    }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                !uiState.permissionsLoaded -> LoadingState()
                uiState.noPermission -> ArtEmptyState(
                    art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
                    title = stringResource(R.string.m13_ai_no_permission_title),
                    message = stringResource(R.string.m13_ai_no_permission_message),
                    modifier = Modifier.fillMaxSize().testTag("ai_no_permission")
                )
                else -> {
                    if (!uiState.isOnline) OfflineBanner(stringResource(R.string.m13_ai_banner_offline), Modifier.testTag("ai_offline"))
                    Box(Modifier.weight(1f)) { MessageList(uiState, listState, onEvent) }
                    if (uiState.quotaExhausted) QuotaCard(uiState)
                    ChatInputBar(
                        state = uiState,
                        onInputChange = { onEvent(AiChatUiEvent.OnInputChanged(it)) },
                        onSend = { onEvent(AiChatUiEvent.OnSend) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageList(uiState: AiChatUiState, listState: LazyListState, onEvent: (AiChatUiEvent) -> Unit) {
    val suggestions = listOf(
        stringResource(R.string.m13_ai_suggest_revenue),
        stringResource(R.string.m13_ai_suggest_tax),
        stringResource(R.string.m13_ai_suggest_stock),
        stringResource(R.string.m13_ai_suggest_einvoice)
    )
    // HAPPY lasts a short moment after a new answer. An answer already on screen when the screen opens does not trigger it.
    val lastAssistantId = (uiState.items.lastOrNull() as? ChatItem.Assistant)?.id
    val initialAssistantId = remember { lastAssistantId }
    var happyActive by remember { mutableStateOf(false) }
    LaunchedEffect(lastAssistantId) {
        if (lastAssistantId != null && lastAssistantId != initialAssistantId) {
            happyActive = true
            delay(HAPPY_HOLD_MS)
            happyActive = false
        }
    }
    val mood = robotMoodFor(uiState, happyActive)
    val lastItemId = uiState.items.lastOrNull()?.id

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(PosSpacing.l),
        verticalArrangement = Arrangement.spacedBy(PosSpacing.l),
        modifier = Modifier.fillMaxSize().testTag("ai_messages")
    ) {
        if (uiState.showSuggestions) {
            item(key = "welcome") { WelcomeCard(mood = mood) }
            item(key = "suggestions") {
                SuggestionChips(suggestions, enabled = uiState.canAsk, onPick = { onEvent(AiChatUiEvent.OnSuggestion(it)) })
            }
        }
        items(uiState.items, key = { it.id }) { item ->
            when (item) {
                is ChatItem.User -> UserBubble(item)
                is ChatItem.Assistant -> AssistantBubble(item, avatarMood = if (item.id == lastItemId) mood else null)
                is ChatItem.Error -> ErrorBubble(item, canRetry = uiState.canAsk, onRetry = { onEvent(AiChatUiEvent.OnRetry(item.id)) })
            }
        }
        if (uiState.isAnswering) item(key = "typing") { TypingBubble() }
    }
}

/** History sheet and its rename/delete dialogs; they float above the chat. */
@Composable
private fun AiChatOverlays(uiState: AiChatUiState, onEvent: (AiChatUiEvent) -> Unit) {
    if (uiState.showHistory) {
        AiHistorySheet(
            conversations = uiState.conversations,
            currentId = uiState.conversationId,
            canSwitch = uiState.canSwitchChat,
            onDismiss = { onEvent(AiChatUiEvent.OnHistoryDismiss) },
            onNewChat = { onEvent(AiChatUiEvent.OnNewChat) },
            onOpen = { onEvent(AiChatUiEvent.OnOpenConversation(it)) },
            onRename = { onEvent(AiChatUiEvent.OnRenameClick(it)) },
            onDelete = { onEvent(AiChatUiEvent.OnDeleteClick(it)) }
        )
    }
    if (uiState.renameTarget != null) {
        AppDialog(
            title = stringResource(R.string.m13_ai_rename_title),
            onDismiss = { onEvent(AiChatUiEvent.OnRenameDismiss) },
            confirmLabel = stringResource(R.string.m13_ai_rename_confirm),
            onConfirm = { onEvent(AiChatUiEvent.OnRenameConfirm) },
            dismissLabel = stringResource(R.string.m13_ai_cancel),
            confirmEnabled = uiState.canConfirmRename
        ) {
            AppTextField(
                value = uiState.renameText,
                onValueChange = { onEvent(AiChatUiEvent.OnRenameTextChanged(it)) },
                label = stringResource(R.string.m13_ai_rename_label),
                maxLength = AiConversationLimits.TITLE_MAX_CHARS
            )
        }
    }
    if (uiState.deleteTarget != null) {
        AppDialog(
            title = stringResource(R.string.m13_ai_delete_title),
            onDismiss = { onEvent(AiChatUiEvent.OnDeleteDismiss) },
            confirmLabel = stringResource(R.string.m13_ai_delete_confirm),
            onConfirm = { onEvent(AiChatUiEvent.OnDeleteConfirm) },
            dismissLabel = stringResource(R.string.m13_ai_cancel),
            destructive = true
        ) { DialogMessage(stringResource(R.string.m13_ai_delete_message)) }
    }
}

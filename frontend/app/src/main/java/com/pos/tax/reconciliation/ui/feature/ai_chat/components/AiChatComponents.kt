package com.pos.tax.reconciliation.ui.feature.ai_chat.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.ai.AiCitation
import com.pos.tax.reconciliation.domain.model.ai.AiLimits
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.feature.ai_chat.AiChatUiState
import com.pos.tax.reconciliation.ui.feature.ai_chat.AiErrorKind
import com.pos.tax.reconciliation.ui.feature.ai_chat.ChatItem
import com.pos.tax.reconciliation.ui.feature.ai_chat.RobotMood
import com.pos.tax.reconciliation.ui.feature.ai_chat.parseUsagePeriod
import com.pos.tax.reconciliation.ui.theme.PosElevation
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Chat-style bubble: the corner on the speaker's side is small. */
private val UserBubbleShape = RoundedCornerShape(
    topStart = PosRadius.card, topEnd = PosRadius.card, bottomStart = PosRadius.card, bottomEnd = PosRadius.bubbleTail
)
private val AssistantBubbleShape = RoundedCornerShape(
    topStart = PosRadius.card, topEnd = PosRadius.card, bottomStart = PosRadius.bubbleTail, bottomEnd = PosRadius.card
)

/** Row with the avatar on the left and a bubble area whose width is capped by [PosSize.chatBubbleMaxFraction]. */
@Composable
private fun AvatarRow(
    avatar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    bubble: @Composable (maxBubbleWidth: Dp) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val maxBubble = maxWidth * PosSize.chatBubbleMaxFraction - PosSize.robotAvatar - PosSpacing.s
        Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), verticalAlignment = Alignment.Top) {
            avatar()
            bubble(maxBubble)
        }
    }
}

/** Small robot next to an assistant row. Static unless [mood] is given (then it is animated). */
@Composable
private fun RobotAvatar(mood: RobotMood?) {
    RobotMascot(mood = mood ?: RobotMood.IDLE, size = PosSize.robotAvatar, animated = mood != null)
}

/** The user's question, on the right. */
@Composable
fun UserBubble(item: ChatItem.User, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        Surface(
            shape = UserBubbleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.CenterEnd).widthIn(max = maxWidth * PosSize.chatBubbleMaxFraction)
        ) {
            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.m)
            )
        }
    }
}

/**
 * The assistant's answer, on the left with a robot avatar. The text is selectable so a long answer can be copied.
 * [avatarMood] is non-null only for the newest answer (animated); older ones show a still robot.
 */
@Composable
fun AssistantBubble(item: ChatItem.Assistant, modifier: Modifier = Modifier, avatarMood: RobotMood? = null) {
    AvatarRow(avatar = { RobotAvatar(avatarMood) }, modifier = modifier) { maxBubble ->
        Surface(shape = AssistantBubbleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.widthIn(max = maxBubble)) {
            Column(Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                SelectionContainer {
                    Text(item.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (item.citations.isNotEmpty()) CitationList(item.citations)
            }
        }
    }
}

/** Chips "[1] 141/2026/NĐ-CP, Điều 5"; tapping one opens its details below the row. Hidden when there are no citations. */
@Composable
private fun CitationList(citations: List<AiCitation>) {
    var openN by remember { mutableStateOf<Int?>(null) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("ai_citations")
    ) {
        citations.forEach { c ->
            val open = openN == c.n
            PillChip(
                label = stringResource(R.string.m13_ai_citation_chip, c.n, c.docNumber, c.article),
                selected = open,
                onClick = { openN = if (open) null else c.n },
                trailingIcon = if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore
            )
        }
    }
    citations.firstOrNull { it.n == openN }?.let { CitationDetail(it) }
}

@Composable
private fun CitationDetail(c: AiCitation) {
    Surface(shape = RoundedCornerShape(PosRadius.tile), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().testTag("ai_citation_detail")) {
        Column(Modifier.padding(PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Text(c.docTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            val place = c.clause?.let { stringResource(R.string.m13_ai_citation_clause, c.article, it) } ?: c.article
            Text(place, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            c.amendedBy?.let {
                Text(stringResource(R.string.m13_ai_citation_amended_by, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "Đang trả lời..." with a small thinking robot, shown while a question is in flight. */
@Composable
fun TypingBubble(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().testTag("ai_typing"), horizontalArrangement = Arrangement.Start) {
        Surface(shape = AssistantBubbleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
                modifier = Modifier.padding(start = PosSpacing.m, end = PosSpacing.l, top = PosSpacing.s, bottom = PosSpacing.s)
            ) {
                RobotMascot(mood = RobotMood.THINKING, size = PosSize.robotInline)
                Text(stringResource(R.string.m13_ai_typing), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Error row (sleepy robot beside the message) with a Retry button that sends the same question again. */
@Composable
fun ErrorBubble(item: ChatItem.Error, canRetry: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val message = when (item.kind) {
        AiErrorKind.Busy -> R.string.m13_ai_err_busy
        AiErrorKind.Timeout -> R.string.m13_ai_err_timeout
        AiErrorKind.Network -> R.string.m13_ai_err_network
        AiErrorKind.Generic -> R.string.m13_ai_err_generic
    }
    AvatarRow(avatar = { RobotAvatar(RobotMood.ERROR) }, modifier = modifier.testTag("ai_error")) { maxBubble ->
        Surface(shape = AssistantBubbleShape, color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.widthIn(max = maxBubble)) {
            Column(Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                OutlinedButton(
                    onClick = onRetry,
                    enabled = canRetry,
                    modifier = Modifier.heightIn(min = PosSize.touch).testTag("ai_retry")
                ) { Text(stringResource(R.string.m13_ai_retry)) }
            }
        }
    }
}

/** Greeting shown while there is no message yet: big robot on top, then title and text, centered. */
@Composable
fun WelcomeCard(modifier: Modifier = Modifier, mood: RobotMood = RobotMood.IDLE) {
    Column(
        modifier.fillMaxWidth().padding(top = PosSpacing.l).testTag("ai_welcome"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s)
    ) {
        RobotMascot(mood = mood, size = PosSize.robotHero, contentDescription = stringResource(R.string.m13_ai_robot_desc))
        Text(
            stringResource(R.string.m13_ai_welcome_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(R.string.m13_ai_welcome_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = PosSpacing.m)
        )
    }
}

/** Suggestion chips in a wrapping row; tapping one sends it at once. Plain texts, no API call to build them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuggestionChips(suggestions: List<String>, enabled: Boolean, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA).testTag("ai_suggestions"),
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s)
    ) {
        suggestions.forEach { text -> SuggestionChip(text, enabled, onPick) }
    }
}

/** One suggestion: at least 48dp tall, pill-shaped, the text wraps instead of being cut. */
@Composable
private fun SuggestionChip(text: String, enabled: Boolean, onPick: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(PosRadius.card),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(CHIP_BORDER, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.heightIn(min = PosSize.touch).clickable(enabled = enabled) { onPick(text) }
    ) {
        Row(Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.s).heightIn(min = PosSize.touch - PosSpacing.l), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** Card shown when the monthly quota is used up; the input below it is locked. */
@Composable
fun QuotaCard(state: AiChatUiState, modifier: Modifier = Modifier) {
    val usage = state.usage ?: return
    val monthYear = parseUsagePeriod(usage.period)
    val title = if (monthYear != null) {
        stringResource(R.string.m13_ai_quota_title_period, usage.limit, monthYear.first, monthYear.second)
    } else {
        stringResource(R.string.m13_ai_quota_title, usage.limit)
    }
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = modifier.fillMaxWidth().testTag("ai_quota")) {
        Row(Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.m), horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                Text(stringResource(R.string.m13_ai_quota_message), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

/**
 * Input pinned at the bottom. The text box and the round Send button have the same height (56dp) and share a bottom
 * edge, so they line up on one line and the button hugs the bottom when the box grows. The counter / error line sits
 * under the row, not inside the box, so it cannot push the box off the button's axis.
 */
@Composable
fun ChatInputBar(state: AiChatUiState, onInputChange: (String) -> Unit, onSend: () -> Unit, modifier: Modifier = Modifier) {
    val tooLong = state.isTooLong || state.serverTooLong
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = PosElevation.bar, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = PosSpacing.l, vertical = PosSpacing.m)) {
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = state.input,
                    onValueChange = onInputChange,
                    enabled = state.inputEnabled,
                    isError = tooLong,
                    placeholder = { Text(stringResource(R.string.m13_ai_input_hint)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    maxLines = INPUT_MAX_LINES,
                    shape = RoundedCornerShape(PosRadius.field),
                    modifier = Modifier.weight(1f).heightIn(min = PosSize.chatSendButton, max = PosSize.chatInputMaxHeight).testTag("ai_input")
                )
                val sendLabel = stringResource(R.string.m13_ai_send)
                FilledIconButton(
                    onClick = onSend,
                    enabled = state.canSend,
                    modifier = Modifier.size(PosSize.chatSendButton).testTag("ai_send")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = sendLabel)
                }
            }
            when {
                tooLong -> Text(
                    stringResource(R.string.m13_ai_err_too_long, AiLimits.MESSAGE_MAX_CHARS),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = PosSpacing.l, top = PosSpacing.xs)
                )
                state.showCounter -> Text(
                    stringResource(R.string.m13_ai_input_counter, state.inputLength, AiLimits.MESSAGE_MAX_CHARS),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = PosSpacing.l, top = PosSpacing.xs)
                )
            }
        }
    }
}

private const val DISABLED_ALPHA = 0.5f
private const val INPUT_MAX_LINES = 5
private val CHIP_BORDER = 1.5.dp

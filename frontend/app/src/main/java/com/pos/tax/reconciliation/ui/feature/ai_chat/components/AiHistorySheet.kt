package com.pos.tax.reconciliation.ui.feature.ai_chat.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.ai.AiConversationSummary
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saved chats of this phone: start a new chat, reopen one to continue it, rename or delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiHistorySheet(
    conversations: List<AiConversationSummary>,
    currentId: String?,
    canSwitch: Boolean,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onOpen: (String) -> Unit,
    onRename: (AiConversationSummary) -> Unit,
    onDelete: (AiConversationSummary) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = PosSpacing.l),
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m)
        ) {
            Text(
                text = stringResource(R.string.m13_ai_history_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            FilledTonalButton(
                onClick = onNewChat,
                enabled = canSwitch,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(text = stringResource(R.string.m13_ai_history_new), modifier = Modifier.padding(start = 6.dp))
            }
            Text(
                text = stringResource(R.string.m13_ai_history_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 460.dp)) {
                if (conversations.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.History,
                        title = stringResource(R.string.m13_ai_history_empty),
                        message = stringResource(R.string.m13_ai_history_empty_hint)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(conversations, key = { it.id }) { conversation ->
                            ConversationRow(
                                conversation = conversation,
                                selected = conversation.id == currentId,
                                enabled = canSwitch,
                                onOpen = { onOpen(conversation.id) },
                                onRename = { onRename(conversation) },
                                onDelete = { onDelete(conversation) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: AiConversationSummary,
    selected: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, border),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onOpen)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = conversation.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatWhen(conversation.updatedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.m13_ai_conv_menu_cd))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.m13_ai_conv_rename)) },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.m13_ai_conv_delete), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

/** Today shows the time, other days the date (day/month/year). */
private fun formatWhen(millis: Long): String {
    val now = System.currentTimeMillis()
    val day = 24L * 60 * 60 * 1000
    val sameDay = (millis + java.util.TimeZone.getDefault().getOffset(millis)) / day ==
        (now + java.util.TimeZone.getDefault().getOffset(now)) / day
    val pattern = if (sameDay) "HH:mm" else "dd/MM/yyyy"
    return SimpleDateFormat(pattern, Locale.US).format(Date(millis))
}

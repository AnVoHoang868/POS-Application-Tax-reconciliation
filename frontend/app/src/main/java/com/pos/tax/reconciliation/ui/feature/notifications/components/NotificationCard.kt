package com.pos.tax.reconciliation.ui.feature.notifications.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import com.pos.tax.reconciliation.domain.model.notification.NotificationEvent
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.feature.notifications.RelativeTime
import com.pos.tax.reconciliation.ui.feature.notifications.relativeTime
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.infoContent
import com.pos.tax.reconciliation.ui.theme.successContent
import com.pos.tax.reconciliation.ui.theme.warningContent

/** Kích thước riêng của thẻ thông báo. */
private object CardDims {
    val minHeight = 72.dp
    val tile = 44.dp
    val dot = 10.dp
}

/** Tông màu theo ý nghĩa: cần xử lý, thành công, bị từ chối hoặc hủy, thông tin. */
private enum class EventTone { Action, Success, Danger, Info }

private class EventStyle(
    val icon: ImageVector,
    val tone: EventTone,
    @StringRes val titleRes: Int?,
    @StringRes val bodyRes: Int?
)

private fun NotificationEvent.style(): EventStyle = when (this) {
    NotificationEvent.RETURN_PENDING ->
        EventStyle(Icons.Default.Undo, EventTone.Action, R.string.noti_ev_return_pending_title, R.string.noti_ev_return_pending_body)
    NotificationEvent.RETURN_APPROVED ->
        EventStyle(Icons.Default.CheckCircle, EventTone.Success, R.string.noti_ev_return_approved_title, R.string.noti_ev_return_approved_body)
    NotificationEvent.RETURN_REJECTED ->
        EventStyle(Icons.Default.Cancel, EventTone.Danger, R.string.noti_ev_return_rejected_title, R.string.noti_ev_return_rejected_body)
    NotificationEvent.STOCK_COUNT_PENDING ->
        EventStyle(Icons.Default.Inventory2, EventTone.Action, R.string.noti_ev_stock_pending_title, R.string.noti_ev_stock_pending_body)
    NotificationEvent.STOCK_COUNT_APPROVED ->
        EventStyle(Icons.Default.CheckCircle, EventTone.Success, R.string.noti_ev_stock_approved_title, R.string.noti_ev_stock_approved_body)
    NotificationEvent.STOCK_COUNT_CANCELLED ->
        EventStyle(Icons.Default.Cancel, EventTone.Danger, R.string.noti_ev_stock_cancelled_title, R.string.noti_ev_stock_cancelled_body)
    NotificationEvent.BANK_TRANSFER_REVIEW ->
        EventStyle(Icons.Default.AccountBalance, EventTone.Info, R.string.noti_ev_bank_review_title, R.string.noti_ev_bank_review_body)
    NotificationEvent.TAX_NEAR_EXEMPT ->
        EventStyle(Icons.Default.Warning, EventTone.Action, R.string.noti_ev_tax_near_title, R.string.noti_ev_tax_near_body)
    NotificationEvent.TAX_EXEMPT_EXCEEDED ->
        EventStyle(Icons.Default.Warning, EventTone.Danger, R.string.noti_ev_tax_exceeded_title, R.string.noti_ev_tax_exceeded_body)
    NotificationEvent.TAX_EINVOICE_DUE_SOON ->
        EventStyle(Icons.Default.Receipt, EventTone.Action, R.string.noti_ev_tax_einv_soon_title, R.string.noti_ev_tax_einv_soon_body)
    NotificationEvent.TAX_EINVOICE_OVERDUE ->
        EventStyle(Icons.Default.Receipt, EventTone.Danger, R.string.noti_ev_tax_einv_overdue_title, R.string.noti_ev_tax_einv_overdue_body)
    NotificationEvent.TAX_REVENUE_BACK_UNDER ->
        EventStyle(Icons.Default.Warning, EventTone.Info, R.string.noti_ev_tax_back_title, R.string.noti_ev_tax_back_body)
    // Loại sự kiện chưa biết: dùng chữ do máy chủ gửi.
    NotificationEvent.UNKNOWN -> EventStyle(Icons.Default.Notifications, EventTone.Info, null, null)
}

@Composable
private fun EventTone.accent(): Color = when (this) {
    EventTone.Action -> warningContent()
    EventTone.Success -> successContent()
    EventTone.Danger -> MaterialTheme.colorScheme.error
    EventTone.Info -> infoContent()
}

@Composable
private fun RelativeTime.label(): String = when (this) {
    RelativeTime.JustNow -> stringResource(R.string.noti_time_just_now)
    is RelativeTime.Minutes -> stringResource(R.string.noti_time_minutes, value)
    is RelativeTime.Hours -> stringResource(R.string.noti_time_hours, value)
    is RelativeTime.Absolute -> text
}

/**
 * Một thông báo: ô biểu tượng theo loại sự kiện, tiêu đề (đậm khi chưa đọc), nội dung, thời gian và chấm chưa đọc.
 * Cả thẻ là một vùng chạm, trình đọc màn hình đọc một lần (tiêu đề, nội dung, thời gian, trạng thái đọc).
 */
@Composable
fun NotificationCard(item: AppNotification, nowMillis: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val style = item.event.style()
    val accent = style.tone.accent()
    val title = style.titleRes?.let { stringResource(it) } ?: item.title
    val body = style.bodyRes?.let { stringResource(it) } ?: item.body
    val time = relativeTime(item.createdAt, nowMillis).label()
    val unreadLabel = stringResource(R.string.noti_unread_cd)
    val openLabel = stringResource(R.string.noti_open_cd)
    val description = listOfNotNull(title, body, time, unreadLabel.takeIf { !item.isRead }).joinToString(". ")
    val scheme = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(PosRadius.card),
        color = if (item.isRead) scheme.surface else scheme.primaryContainer.copy(alpha = 0.35f),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClickLabel = openLabel, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            }
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.defaultMinSize(minHeight = CardDims.minHeight).padding(PosSpacing.l)
        ) {
            AppIconTile(
                icon = style.icon, container = accent.copy(alpha = 0.13f), content = accent, size = CardDims.tile
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (item.isRead) FontWeight.Medium else FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Text(text = time, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
            if (!item.isRead) {
                Box(Modifier.padding(top = PosSpacing.xs).size(CardDims.dot).background(scheme.primary, CircleShape).clearAndSetSemantics {})
            }
        }
    }
}

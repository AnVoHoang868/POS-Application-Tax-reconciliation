package com.pos.tax.reconciliation.ui.feature.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import com.pos.tax.reconciliation.ui.feature.ai_chat.RobotMood
import com.pos.tax.reconciliation.ui.feature.ai_chat.components.RobotMascot
import com.pos.tax.reconciliation.ui.theme.PosSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.common.popIn
import com.pos.tax.reconciliation.ui.feature.staff.roleLabelRes
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.OnBrandMuted
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Compact header of the Dashboard tabs other than "Thêm": tab title on the left, the notification bell on the right.
 * Same teal [AppHero] as the greeting header, so the status bar is handled the same way.
 */
@Composable
fun DashboardTabHeader(
    title: String,
    onNotificationsClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Số thông báo chưa đọc hiện trên chuông (0 thì ẩn chấm). */
    unreadCount: Int = 0,
    /** Optional button placed left of the bell (the AI assistant on the Overview tab). */
    action: (@Composable () -> Unit)? = null
) {
    AppHero(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.padding(start = PosSpacing.l, end = PosSpacing.m, top = PosSpacing.xs, bottom = PosSpacing.m)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = AppWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            action?.invoke()
            IconButton(
                onClick = onNotificationsClick,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.White.copy(alpha = 0.18f),
                    contentColor = AppWhite
                )
            ) {
                NotificationBell(unreadCount)
            }
        }
    }
}

/**
 * Đầu trang Dashboard (nền teal đậm): ảnh đại diện bên trái (chạm để mở hồ sơ), lời chào + tên cửa hàng + vai trò
 * căn giữa, nút thông báo bên phải, dải mất mạng bên dưới.
 */
@Composable
fun DashboardHeader(
    storeName: String,
    userName: String,
    role: UserRole,
    online: Boolean,
    onNotificationsClick: () -> Unit,
    modifier: Modifier = Modifier,
    unreadCount: Int = 0,
    avatarUrl: String? = null,
    onProfileClick: () -> Unit = {}
) {
    Column(modifier = modifier) {
        AppHero {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 14.dp)
            ) {
                // Vòng trắng quanh ảnh đại diện; cả vòng là vùng chạm 48dp.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .popIn()
                        .size(42.dp)
                        .clip(CircleShape)
                        .border(2.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                        .background(AppWhite, CircleShape)
                        .clickable(role = Role.Button, onClick = onProfileClick)
                ) {
                    AppAvatar(name = userName, size = 38.dp, imageUrl = avatarUrl)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(id = R.string.m1_dash_greeting, userName),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = AppWhite,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val roleText = stringResource(id = roleLabelRes(role))
                    Text(
                        text = if (storeName.isNotBlank()) "$storeName · $roleText" else roleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnBrandMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onNotificationsClick,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.18f),
                        contentColor = AppWhite
                    )
                ) {
                    NotificationBell(unreadCount)
                }
            }
        }
        AnimatedVisibility(
            visible = !online,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            OfflineBanner(text = stringResource(id = R.string.m1_dash_offline_banner))
        }
    }
}

/** Small AI assistant button of the Overview header, same round look as the bell; the label is the accessibility text. */
@Composable
fun AiHeaderButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.m13_ai_fab)
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = AppWhite),
        modifier = modifier
            .semantics { contentDescription = description }
            .testTag("dashboard_ai_fab")
    ) {
        RobotMascot(mood = RobotMood.IDLE, size = PosSize.robotAvatar)
    }
}

private const val MAX_BADGE = 99

/** Biểu tượng chuông; có chấm số khi còn thông báo chưa đọc (tối đa "99+"), mô tả đọc kèm số chưa đọc. */
@Composable
private fun NotificationBell(unreadCount: Int) {
    val description = if (unreadCount > 0) {
        stringResource(R.string.noti_bell_unread_cd, unreadCount)
    } else {
        stringResource(R.string.noti_bell_cd)
    }
    BadgedBox(
        badge = {
            if (unreadCount > 0) {
                Badge { Text(if (unreadCount > MAX_BADGE) "$MAX_BADGE+" else unreadCount.toString()) }
            }
        }
    ) {
        Icon(imageVector = Icons.Outlined.Notifications, contentDescription = description)
    }
}

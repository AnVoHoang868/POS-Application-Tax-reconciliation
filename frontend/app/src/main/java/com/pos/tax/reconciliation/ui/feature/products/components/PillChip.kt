package com.pos.tax.reconciliation.ui.feature.products.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Chip bo tròn kiểu thiết kế: chọn thì nền teal chữ trắng, chưa chọn thì nền trắng viền nhạt.
 * Chỉ là phần trình bày; hành vi do nơi gọi quyết định qua [onClick].
 */
@Composable
internal fun PillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    danger: Boolean = false,
    /** Số nhỏ hiện cuối chip (số bộ lọc đang bật). */
    badge: Int? = null
) {
    val container = when {
        danger -> MaterialTheme.colorScheme.errorContainer
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surface
    }
    val content = when {
        danger -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val iconTint: Color = when {
        danger -> content
        selected -> content
        else -> MaterialTheme.colorScheme.primary
    }
    // Vùng chạm THẬT cao tối thiểu 48dp: onClick nằm ở hộp ngoài (không còn ở Surface 36dp như bản cũ, gốc lỗi chip 36dp của M7).
    // Phần nhìn thấy vẫn cao đúng [height] như thiết kế. Trạng thái chọn được đọc cho trình đọc màn hình.
    androidx.compose.foundation.layout.Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
    ) {
        Surface(
            shape = RoundedCornerShape(height / 2),
            color = container,
            border = if (selected || danger) null else BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.defaultMinSize(minHeight = height)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(height).padding(horizontal = if (leadingIcon != null) 12.dp else 15.dp)
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, null, tint = iconTint, modifier = Modifier.size(17.dp))
                    androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = content,
                    maxLines = 1
                )
                if (badge != null) {
                    androidx.compose.foundation.layout.Spacer(Modifier.size(7.dp))
                    androidx.compose.foundation.layout.Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                            .background(
                                if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                androidx.compose.foundation.shape.CircleShape
                            )
                            .padding(horizontal = 5.dp)
                    ) {
                        Text(
                            text = badge.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                if (trailingIcon != null) {
                    androidx.compose.foundation.layout.Spacer(Modifier.size(4.dp))
                    Icon(trailingIcon, null, tint = content, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

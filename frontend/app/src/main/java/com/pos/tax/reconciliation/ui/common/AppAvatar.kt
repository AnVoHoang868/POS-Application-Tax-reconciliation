package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.AvatarPalette

/** Màu nhấn ổn định theo tên: cùng một tên luôn ra cùng một màu. */
fun avatarColorFor(name: String): Color =
    AvatarPalette[(name.trim().lowercase().hashCode() and Int.MAX_VALUE) % AvatarPalette.size]

/** Chữ cái đầu của tối đa hai từ cuối của tên, viết hoa ("Nguyễn Văn An" -> "VA"). */
fun initialsOf(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> ""
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words[words.size - 2].take(1) + words.last().take(1)).uppercase()
    }
}

/** Ảnh đại diện tròn bằng chữ cái, màu theo tên. */
@Composable
fun AppAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    muted: Boolean = false
) {
    val accent = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else avatarColorFor(name)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .background(accent.copy(alpha = 0.16f), CircleShape)
    ) {
        Text(
            text = initialsOf(name),
            color = accent,
            fontWeight = FontWeight.Bold,
            style = if (size >= 64.dp) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium
        )
    }
}

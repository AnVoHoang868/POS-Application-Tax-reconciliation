package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.SemanticInfo
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/** Sắc thái của nhãn trạng thái; màu lấy từ theme nên đổi theo giao diện sáng/tối. */
enum class ChipTone { Success, Warning, Error, Info, Neutral }

@Composable
private fun ChipTone.color(): Color = when (this) {
    ChipTone.Success -> SemanticSuccess
    ChipTone.Warning -> SemanticWarning
    ChipTone.Error -> MaterialTheme.colorScheme.error
    ChipTone.Info -> SemanticInfo
    ChipTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Màu nhấn của sắc thái, dùng cho biểu tượng hoặc thanh tiến độ đi cùng nhãn trạng thái. */
@Composable
fun ChipTone.accentColor(): Color = color()

/** Nhãn trạng thái nhỏ bo tròn: nền là màu chữ pha loãng, có thể kèm biểu tượng. */
@Composable
fun AppStatusChip(
    text: String,
    tone: ChipTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val color = tone.color()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
    }
}

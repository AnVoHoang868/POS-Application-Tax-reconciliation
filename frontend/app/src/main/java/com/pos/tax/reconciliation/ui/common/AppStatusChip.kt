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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.InfoContainer
import com.pos.tax.reconciliation.ui.theme.SemanticInfo
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import com.pos.tax.reconciliation.ui.theme.SuccessContainer
import com.pos.tax.reconciliation.ui.theme.WarningContainer
import com.pos.tax.reconciliation.ui.theme.infoContent
import com.pos.tax.reconciliation.ui.theme.successContent
import com.pos.tax.reconciliation.ui.theme.warningContent

/** Sắc thái của nhãn trạng thái; màu lấy từ theme nên đổi theo giao diện sáng/tối. */
enum class ChipTone { Success, Warning, Error, Info, Neutral }

/** Cỡ chip: [Regular] là cỡ cũ; [Large] chữ `labelLarge`, biểu tượng 16dp (dải trạng thái nổi bật). */
enum class ChipSize { Regular, Large }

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

/**
 * Bộ màu của một sắc thái: nhấn (vạch, thanh, biểu tượng), nền tonal và màu chữ/biểu tượng trên nền đó.
 * Chữ [onContainer] đạt tương phản 4,5:1 ở cả giao diện sáng và tối (khác [accent], không đủ tương phản làm chữ).
 */
data class StatusTone(val accent: Color, val container: Color, val onContainer: Color)

/** Tra [StatusTone] theo [ChipTone]; nền sáng dùng pastel, nền tối dùng nhấn pha loãng (alpha 0,22). */
@Composable
fun statusTone(tone: ChipTone): StatusTone {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    return when (tone) {
        ChipTone.Success -> StatusTone(SemanticSuccess, if (dark) SemanticSuccess.copy(alpha = 0.22f) else SuccessContainer, successContent())
        ChipTone.Warning -> StatusTone(SemanticWarning, if (dark) SemanticWarning.copy(alpha = 0.22f) else WarningContainer, warningContent())
        ChipTone.Info -> StatusTone(SemanticInfo, if (dark) SemanticInfo.copy(alpha = 0.22f) else InfoContainer, infoContent())
        ChipTone.Error -> StatusTone(scheme.error, scheme.errorContainer, scheme.onErrorContainer)
        ChipTone.Neutral -> StatusTone(scheme.onSurfaceVariant, scheme.surfaceContainerHigh, scheme.onSurfaceVariant)
    }
}

/**
 * Nhãn trạng thái nhỏ bo tròn, có thể kèm biểu tượng. Mặc định giữ diện mạo cũ (nền là màu chữ pha loãng, các module
 * khác không đổi). [accessible] = true dùng [statusTone]: chữ đạt tương phản 4,5:1 (M11 bật).
 */
@Composable
fun AppStatusChip(
    text: String,
    tone: ChipTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accessible: Boolean = false,
    size: ChipSize = ChipSize.Regular
) {
    val legacy = tone.color()
    val status = statusTone(tone)
    val background = if (accessible) status.container else legacy.copy(alpha = 0.13f)
    val content = if (accessible) status.onContainer else legacy
    val large = size == ChipSize.Large
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = if (large) 12.dp else 10.dp, vertical = if (large) 6.dp else 4.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(if (large) 16.dp else 14.dp))
        Text(
            text,
            style = if (large) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
            color = content,
            fontWeight = FontWeight.SemiBold
        )
    }
}

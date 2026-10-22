package com.pos.tax.reconciliation.ui.feature.imports.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pos.tax.reconciliation.ui.theme.SemanticInfo
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

enum class ImportNoticeTone { Info, Warning }

/** Khung lưu ý màu nhạt có biểu tượng (xanh dương = gợi ý, vàng = cảnh báo) theo thiết kế phiếu nhập. */
@Composable
internal fun ImportNoticeBox(text: String, tone: ImportNoticeTone, modifier: Modifier = Modifier) {
    val color = if (tone == ImportNoticeTone.Warning) SemanticWarning else SemanticInfo
    val icon = if (tone == ImportNoticeTone.Warning) Icons.Default.ErrorOutline else Icons.Default.Info
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

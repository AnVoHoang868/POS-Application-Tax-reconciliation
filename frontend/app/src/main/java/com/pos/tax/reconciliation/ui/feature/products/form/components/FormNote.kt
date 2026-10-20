package com.pos.tax.reconciliation.ui.feature.products.form.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/** Khung lưu ý nền nhạt trong form: màu thương hiệu cho thông tin, màu vàng cho điều kiện đang chặn. */
@Composable
internal fun FormNote(text: String, icon: ImageVector, warning: Boolean = false, modifier: Modifier = Modifier) {
    val tone = if (warning) SemanticWarning else MaterialTheme.colorScheme.primary
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tone.copy(alpha = if (warning) 0.16f else 0.08f))
            .padding(12.dp)
    ) {
        Icon(icon, null, tint = tone, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Từ cỡ chữ này trở lên hàng xếp dọc (nhãn trên, giá trị dưới). */
private const val STACK_FONT_SCALE = 1.15f

/**
 * Hàng nhãn/giá trị cục bộ của M6 (không sửa `DetailRow` dùng chung): nhãn một dòng (tối đa 50% bề rộng, không còn cột
 * cố định 36%/120dp làm nhãn xuống dòng), giá trị căn phải và xuống dòng được. Font >= 115%: nhãn trên, giá trị dưới (nhãn dài như "Số ngày bảo hành" không còn bị cắt "…").
 */
@Composable
fun WarrantyFieldRow(label: String, value: String, modifier: Modifier = Modifier) {
    val stacked = LocalDensity.current.fontScale >= STACK_FONT_SCALE
    if (stacked) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    } else {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val labelMax = maxWidth / 2
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.Top) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = labelMax)
                )
                Text(value, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
    }
}

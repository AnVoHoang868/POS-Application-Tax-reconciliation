package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.PosRadius

/**
 * Ô chọn dạng thẻ (danh mục, tài khoản, kỳ): hàng cao >= 56dp, tile bên trái, giá trị (2 dòng được) ở giữa,
 * mũi tên bên phải. Chạm mở bảng đáy như cũ. Lỗi: viền và chữ lỗi dưới thẻ.
 */
@Composable
fun ChoiceCard(
    label: String,
    value: String?,
    placeholder: String,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    error: String? = null,
    highlightError: Boolean = false,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val isError = error != null || highlightError
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(PosRadius.field),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(if (isError) 2.dp else 1.dp, if (isError) scheme.error else scheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                leading()
                Column(Modifier.weight(1f)) {
                    Text(
                        value ?: placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (value != null) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (value != null) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 2
                    )
                    if (supporting != null) {
                        Text(supporting, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = scheme.onSurfaceVariant)
            }
        }
        if (error != null) {
            Text(error, style = MaterialTheme.typography.labelLarge, color = scheme.error, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

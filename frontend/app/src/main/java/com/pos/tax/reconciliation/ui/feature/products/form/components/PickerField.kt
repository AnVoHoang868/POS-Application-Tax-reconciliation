package com.pos.tax.reconciliation.ui.feature.products.form.components

import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.HorizontalDivider
import com.pos.tax.reconciliation.ui.common.AppDropdownMenu
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Ô chọn một giá trị trong danh sách (giá trị null = "không chọn"). */
@Composable
internal fun PickerField(
    label: String,
    valueText: String,
    options: List<Pair<String?, String>>,
    onSelect: (String?) -> Unit,
    enabled: Boolean,
    footerLabel: String? = null,
    onFooterClick: (() -> Unit)? = null,
    blockedKeys: Set<String> = emptySet(),
    blockedBadge: String? = null,
    onBlockedClick: ((String) -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    .clickable(enabled = enabled) { expanded = true }
                    .padding(horizontal = 16.dp, vertical = 15.dp)
            ) {
                Text(valueText, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (key, text) ->
                    if (key != null && key in blockedKeys) {
                        // Mục chưa hỗ trợ: hiện mờ kèm nhãn, bấm vào không chọn mà báo lý do.
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (blockedBadge != null) {
                                        Text(blockedBadge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            },
                            onClick = { expanded = false; onBlockedClick?.invoke(key) }
                        )
                    } else {
                        DropdownMenuItem(text = { Text(text) }, onClick = { expanded = false; onSelect(key) })
                    }
                }
                if (footerLabel != null && onFooterClick != null) {
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(footerLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) },
                        leadingIcon = { Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = { expanded = false; onFooterClick() }
                    )
                }
            }
        }
    }
}

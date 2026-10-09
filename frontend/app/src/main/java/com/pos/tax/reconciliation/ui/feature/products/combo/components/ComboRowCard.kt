package com.pos.tax.reconciliation.ui.feature.products.combo.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.products.combo.ComboEditorUiEvent
import com.pos.tax.reconciliation.ui.feature.products.combo.ComboRow
import com.pos.tax.reconciliation.ui.feature.products.components.ProductThumb

/** Một thành phần của combo: ảnh chữ cái đầu, tên, SKU, bộ chỉnh số lượng và nút bỏ thành phần. */
@Composable
internal fun ComboRowCard(row: ComboRow, onEvent: (ComboEditorUiEvent) -> Unit, enabled: Boolean) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(start = 14.dp, top = 12.dp, end = 6.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProductThumb(null, row.name, Modifier.size(44.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        row.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(row.sku, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onEvent(ComboEditorUiEvent.OnRemoveRow(row.productId)) }, enabled = enabled) {
                    Icon(Icons.Default.Close, stringResource(R.string.m2_combo_remove), tint = MaterialTheme.colorScheme.error)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, end = 8.dp)
            ) {
                Text(
                    stringResource(R.string.m2_combo_quantity),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                QuantityStepper(
                    value = row.quantityText,
                    error = row.quantityError,
                    enabled = enabled,
                    onChange = { onEvent(ComboEditorUiEvent.OnQuantityChanged(row.productId, it)) }
                )
            }
        }
    }
}

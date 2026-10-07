package com.pos.tax.reconciliation.ui.feature.products.combo.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.products.combo.ComboEditorUiEvent
import com.pos.tax.reconciliation.ui.feature.products.combo.ComboRow

@Composable
internal fun ComboRowCard(row: ComboRow, onEvent: (ComboEditorUiEvent) -> Unit, enabled: Boolean) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp, end = 4.dp)
        ) {
            Column(Modifier.weight(1f).padding(top = 28.dp)) {
                Text(row.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(row.sku, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AppTextField(
                value = row.quantityText,
                onValueChange = { onEvent(ComboEditorUiEvent.OnQuantityChanged(row.productId, it)) },
                label = stringResource(R.string.m2_combo_quantity),
                error = row.quantityError,
                keyboardType = KeyboardType.Decimal,
                maxLength = 10,
                enabled = enabled,
                modifier = Modifier.width(112.dp)
            )
            IconButton(onClick = { onEvent(ComboEditorUiEvent.OnRemoveRow(row.productId)) }, enabled = enabled) {
                Icon(Icons.Default.Close, stringResource(R.string.m2_combo_remove))
            }
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.products.combo.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.feature.products.parseQuantity

private const val STEP = 1.0
private const val MIN_AFTER_STEP = 1.0
private const val MAX_LENGTH = 10

/** Bộ chỉnh số lượng: nút − / ô nhập / nút + (mỗi lần ±1, tối thiểu 1); vẫn nhập tay được số lẻ. */
@Composable
internal fun QuantityStepper(
    value: String,
    error: String?,
    enabled: Boolean,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val current = parseQuantity(value) ?: 0.0
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilledTonalIconButton(
                onClick = { onChange(formatQuantity((current - STEP).coerceAtLeast(MIN_AFTER_STEP))) },
                enabled = enabled && current > MIN_AFTER_STEP,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.Remove, stringResource(R.string.ux_combo_quantity_decrease), Modifier.size(20.dp))
            }
            OutlinedTextField(
                value = value,
                onValueChange = { if (it.length <= MAX_LENGTH) onChange(it) },
                enabled = enabled,
                isError = error != null,
                singleLine = true,
                textStyle = TextStyle(
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                    fontSize = MaterialTheme.typography.titleMedium.fontSize,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.width(76.dp)
            )
            FilledTonalIconButton(
                onClick = { onChange(formatQuantity(current + STEP)) },
                enabled = enabled,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.Add, stringResource(R.string.ux_combo_quantity_increase), Modifier.size(20.dp))
            }
        }
        if (error != null) {
            Text(error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

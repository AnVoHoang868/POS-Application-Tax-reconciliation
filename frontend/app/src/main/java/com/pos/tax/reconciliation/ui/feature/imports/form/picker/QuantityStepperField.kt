package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportLineRules

private const val QUANTITY_MAX_LENGTH = 14

/**
 * Ô số lượng theo thiết kế: nhãn phía trên, hàng gồm nút − (56dp), ô số căn giữa chữ đậm, nút + (56dp),
 * cả ba cùng một đường tâm; lỗi hiện dưới cả hàng. Giá trị là chuỗi số thập phân dùng dấu '.'.
 */
@Composable
internal fun QuantityStepperField(
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    modifier: Modifier = Modifier
) {
    fun step(delta: Int) {
        val current = ImportLineRules.parseQuantity(value) ?: 0.0
        val next = (current + delta).coerceAtLeast(1.0)
        onValueChange(java.math.BigDecimal.valueOf(next).stripTrailingZeros().toPlainString())
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.m3i_field_quantity),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedIconButton(onClick = { step(-1) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.size(56.dp)) {
                Icon(
                    Icons.Default.Remove,
                    contentDescription = stringResource(R.string.m3i_qty_decrease),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            OutlinedTextField(
                value = value,
                onValueChange = { onValueChange(ImportLineRules.sanitizeQuantity(it).take(QUANTITY_MAX_LENGTH)) },
                singleLine = true,
                isError = error != null,
                textStyle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    errorContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.weight(1f)
            )
            OutlinedIconButton(onClick = { step(1) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.size(56.dp)) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.m3i_qty_increase),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

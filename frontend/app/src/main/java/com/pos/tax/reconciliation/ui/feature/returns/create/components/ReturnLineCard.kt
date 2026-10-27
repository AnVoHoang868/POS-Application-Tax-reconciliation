package com.pos.tax.reconciliation.ui.feature.returns.create.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.toDecimal
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.returns.create.ReturnLineDraft
import java.math.BigDecimal

/**
 * Một dòng hàng có thể trả. Chọn dòng để nhập số lượng (có nút tăng/giảm), chọn nhập lại kho hay ghi hủy và lý do.
 * [locked]: hóa đơn có voucher, dòng luôn được chọn và số lượng cố định.
 */
@Composable
internal fun ReturnLineCard(
    draft: ReturnLineDraft,
    locked: Boolean,
    onToggle: () -> Unit,
    onQuantityChange: (String) -> Unit,
    onRestockChange: (Boolean) -> Unit,
    onReasonChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val line = draft.line
    val borderColor = if (draft.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val container = if (draft.selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = container,
        border = BorderStroke(if (draft.selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !locked, onClick = onToggle)
            ) {
                Checkbox(checked = draft.selected, onCheckedChange = { onToggle() }, enabled = !locked)
                Column(Modifier.weight(1f).padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(line.productName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = line.sku,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            R.string.returns_create_line_sold,
                            line.quantity.toDisplayString(),
                            line.returnedQuantity.toDisplayString()
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    line.serial?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            text = stringResource(R.string.returns_create_line_serial, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (draft.children.isNotEmpty()) {
                ReturnComboChildren(draft.children)
            }
            if (draft.selected) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val current = draft.quantityInput.toDecimal()
                val max = line.returnableQuantity
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton(
                        onClick = { onQuantityChange(current.subtract(BigDecimal.ONE).max(BigDecimal.ZERO).toDisplayString()) },
                        enabled = !locked && current.signum() > 0,
                        modifier = Modifier.padding(top = 4.dp).size(48.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.returns_create_qty_decrease))
                    }
                    AppTextField(
                        value = draft.quantityInput,
                        onValueChange = onQuantityChange,
                        label = stringResource(R.string.returns_create_line_quantity),
                        enabled = !locked,
                        keyboardType = KeyboardType.Decimal,
                        error = draft.quantityErrorRes?.let { stringResource(it) },
                        helper = stringResource(R.string.returns_create_line_max, max.toDisplayString()),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(
                        onClick = { onQuantityChange(current.add(BigDecimal.ONE).min(max).toDisplayString()) },
                        enabled = !locked && current < max,
                        modifier = Modifier.padding(top = 4.dp).size(48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.returns_create_qty_increase))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.returns_create_restock),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(
                                if (draft.restock) R.string.returns_create_restock_on_hint
                                else R.string.returns_create_restock_off_hint
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = draft.restock, onCheckedChange = onRestockChange)
                }
                AppTextField(
                    value = draft.reason,
                    onValueChange = onReasonChange,
                    label = stringResource(R.string.returns_create_line_reason),
                    maxLength = 200,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

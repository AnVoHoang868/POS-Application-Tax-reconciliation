package com.pos.tax.reconciliation.ui.feature.pos.cart.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.CartItem
import com.pos.tax.reconciliation.domain.model.pos.StockShortage
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.picker.stockText
import com.pos.tax.reconciliation.ui.feature.products.components.ProductThumb
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.feature.products.parseQuantity

/**
 * Một dòng giỏ hàng. Số tiền là tạm tính (máy chủ tính lại khi chốt đơn); người có `price.override` đổi được giá bán của dòng
 * ([canOverridePrice]), dòng đã đổi giá hiện giá gốc gạch ngang và nút về giá gốc. Dòng có serial luôn là 1 đơn vị nên không có nút
 * đổi số lượng. [shortage]: sản phẩm của dòng đang vượt tồn bán được (hiện cảnh báo đỏ).
 */
@Composable
internal fun CartLineCard(
    item: CartItem,
    onQuantityChange: (Double) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    shortage: StockShortage? = null,
    canOverridePrice: Boolean = false,
    onChangePrice: () -> Unit = {},
    onRestorePrice: () -> Unit = {}
) {
    var editQuantity by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProductThumb(item.product.imageUrl, item.product.name, Modifier.size(48.dp), cornerRadius = 12.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.product.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.serial != null) {
                        Text(
                            text = stringResource(R.string.pos_line_serial, item.serial),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val overridden = item.priceOverride != null
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (overridden) {
                            Text(
                                text = CurrencyFormatter.formatVnd(item.product.sellingPrice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textDecoration = TextDecoration.LineThrough
                            )
                        }
                        Text(
                            text = CurrencyFormatter.formatVnd(item.unitPrice),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (overridden) FontWeight.SemiBold else null,
                            color = if (overridden) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (shortage != null) {
                        Text(
                            text = if (shortage.available.signum() > 0) {
                                stringResource(R.string.pos_line_stock_short, stockText(shortage.available, item.product.unit))
                            } else {
                                stringResource(R.string.pos_stock_out)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (overridden) {
                        Text(
                            text = stringResource(R.string.pos_line_price_changed),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    if (canOverridePrice) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onChangePrice, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text(stringResource(R.string.pos_line_change_price), style = MaterialTheme.typography.labelLarge)
                            }
                            if (overridden) {
                                TextButton(onClick = onRestorePrice, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text(stringResource(R.string.pos_line_restore_price), style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, stringResource(R.string.pos_line_remove), tint = MaterialTheme.colorScheme.error)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.requiresSerial) {
                    Text(
                        text = stringResource(R.string.pos_line_one_unit),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    IconButton(onClick = { onQuantityChange(item.quantity - 1.0) }) {
                        Icon(Icons.Default.Remove, stringResource(R.string.pos_line_decrease))
                    }
                    Text(
                        text = formatQuantity(item.quantity),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { editQuantity = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    IconButton(onClick = { onQuantityChange(item.quantity + 1.0) }) {
                        Icon(Icons.Default.Add, stringResource(R.string.pos_line_increase))
                    }
                }
                Text(
                    text = CurrencyFormatter.formatVnd(item.estimatedAmount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (editQuantity) {
        QuantityDialog(
            initial = item.quantity,
            onDismiss = { editQuantity = false },
            onConfirm = {
                editQuantity = false
                onQuantityChange(it)
            }
        )
    }
}

@Composable
private fun QuantityDialog(initial: Double, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var text by remember { mutableStateOf(formatQuantity(initial).replace(".", "")) }
    val parsed = parseQuantity(text)
    AppDialog(
        title = stringResource(R.string.pos_quantity_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.common_confirm),
        dismissLabel = stringResource(R.string.common_cancel),
        confirmEnabled = parsed != null && parsed > 0.0,
        onConfirm = { parsed?.let(onConfirm) }
    ) {
        AppTextField(
            value = text,
            onValueChange = { text = it },
            label = stringResource(R.string.pos_quantity_label),
            keyboardType = KeyboardType.Decimal,
            maxLength = 12
        )
    }
}

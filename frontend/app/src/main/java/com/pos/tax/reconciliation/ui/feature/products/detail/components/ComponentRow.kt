package com.pos.tax.reconciliation.ui.feature.products.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.domain.model.product.ComboComponent
import com.pos.tax.reconciliation.ui.feature.products.components.ProductThumb
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity

/** Một thành phần trong chi tiết combo: ảnh chữ cái đầu, tên, SKU và số lượng nổi bật bên phải. */
@Composable
internal fun ComponentRow(component: ComboComponent) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
    ) {
        ProductThumb(component.imageUrl, component.name, Modifier.size(48.dp), cornerRadius = 14.dp)
        Column(Modifier.weight(1f)) {
            Text(
                component.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(component.sku, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "× ${formatQuantity(component.quantity)}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

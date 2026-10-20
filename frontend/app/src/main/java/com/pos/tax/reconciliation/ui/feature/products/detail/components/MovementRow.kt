package com.pos.tax.reconciliation.ui.feature.products.detail.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.StockMovement
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess

@Composable
internal fun MovementRow(m: StockMovement) {
    val label = when (m.movementType.uppercase()) {
        "IMPORT", "PURCHASE", "RECEIPT" -> R.string.m2_movement_import
        "SALE", "SALE_ISSUE" -> R.string.m2_movement_sale
        "RETURN", "SALE_RETURN" -> R.string.m2_movement_return
        "ADJUST", "ADJUSTMENT" -> R.string.m2_movement_adjust
        "COUNT", "STOCK_COUNT" -> R.string.m2_movement_count
        else -> R.string.m2_movement_other
    }
    val positive = m.quantity >= 0
    val tone = if (positive) SemanticSuccess else MaterialTheme.colorScheme.error
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp).background(tone.copy(alpha = 0.12f), RoundedCornerShape(13.dp))
        ) {
            Icon(
                if (positive) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                m.occurredAt.take(16).replace('T', ' '),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            val sign = if (m.quantity > 0) "+" else ""
            Text(
                "$sign${formatQuantity(m.quantity)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (m.quantity >= 0) SemanticSuccess else MaterialTheme.colorScheme.error
            )
            Text(
                stringResource(R.string.m2_detail_balance_after, formatQuantity(m.balanceAfter)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

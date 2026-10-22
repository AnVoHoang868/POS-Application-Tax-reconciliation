package com.pos.tax.reconciliation.ui.feature.imports.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/**
 * Ba mốc giá để người nhập đối chiếu trước khi gõ giá nhập: giá nhập gần nhất, giá vốn bình quân và giá bán.
 * Giá nhập và giá vốn là null khi người dùng không có quyền xem (máy chủ ẩn), khi đó chỉ hiện giá bán.
 */
@Composable
internal fun ImportPriceReference(
    lastPurchase: Long?,
    averageCost: Long?,
    selling: Long?,
    modifier: Modifier = Modifier
) {
    val items = buildList {
        lastPurchase?.let { add(stringResource(R.string.m3i_line_ref_last) to it) }
        averageCost?.let { add(stringResource(R.string.m3i_line_ref_cost) to it) }
        selling?.let { add(stringResource(R.string.m3i_line_ref_selling) to it) }
    }
    if (items.isEmpty()) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items.forEach { (label, value) ->
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(
                    CurrencyFormatter.formatVnd(value),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

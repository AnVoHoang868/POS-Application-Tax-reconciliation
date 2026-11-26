package com.pos.tax.reconciliation.ui.feature.reports.components.products

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard

import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.formatQuantity
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Position badge, name and SKU, the three figures (profit only when the server sent it) and a bar relative to the leader. */
@Composable
fun TopProductRow(position: Int, product: TopProduct, share: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier.testTag("rep_top_${product.productId}"), onClick = onClick) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(PosSpacing.l).semantics(mergeDescendants = true) {}
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                PositionBadge(position)
                Column(Modifier.weight(1f)) {
                    Text(product.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    product.sku?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            stringResource(R.string.rep_top_sku, it),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.rep_top_figures, formatQuantity(product.quantity), money(product.revenue)),
                style = MaterialTheme.typography.bodyMedium
            )
            product.profit?.let {
                Text(
                    stringResource(R.string.rep_top_profit, money(it)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LinearProgressIndicator(
                progress = { share },
                modifier = Modifier.fillMaxWidth().height(PosSize.progress).clip(CircleShape),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

@Composable
private fun PositionBadge(position: Int) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(PosSize.reportRankBadge).background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
    ) {
        Text(
            position.toString(),
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

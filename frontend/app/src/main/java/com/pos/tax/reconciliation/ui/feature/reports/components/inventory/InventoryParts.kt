package com.pos.tax.reconciliation.ui.feature.reports.components.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.InventoryItem
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportSummaryCard
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.formatQuantity
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

@Composable
fun InventorySummary(page: InventoryPage) {
    ReportSummaryCard(
        caption = stringResource(R.string.rep_inv_total_value),
        hero = money(page.totalValue),
        heroColor = MaterialTheme.colorScheme.onSurface,
        rows = listOf(
            stringResource(R.string.rep_inv_total_qty) to formatQuantity(page.totalQuantity),
            stringResource(R.string.rep_inv_products) to page.productCount.toString()
        ),
        modifier = Modifier.testTag("rep_inventory_summary")
    )
}

/** One product of the stock list: name, SKU, quantity at average cost and the value. */
@Composable
fun InventoryRow(item: InventoryItem, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(vertical = PosSpacing.xs)
            .semantics(mergeDescendants = true) {}.testTag("rep_inv_${item.productId}")
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.sku?.takeIf { it.isNotBlank() }?.let {
                Text(stringResource(R.string.rep_top_sku, it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                stringResource(R.string.rep_inv_row_detail, formatQuantity(item.quantity), money(item.averageCost)).keepCurrencyTogether(),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            money(item.value).keepCurrencyTogether(),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.End
        )
    }
}

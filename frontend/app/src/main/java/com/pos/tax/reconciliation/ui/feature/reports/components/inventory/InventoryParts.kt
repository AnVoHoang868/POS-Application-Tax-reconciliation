package com.pos.tax.reconciliation.ui.feature.reports.components.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportShareBar
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStat
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStatTrio
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.formatQuantity
import com.pos.tax.reconciliation.ui.feature.reports.sharePercent
import com.pos.tax.reconciliation.ui.feature.reports.topShareOfTotal
import com.pos.tax.reconciliation.ui.feature.reports.valueShare
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val TOP_STOCK_COUNT = 5

/**
 * Three KPI columns (value, quantity, product count; all cover every product) and, when the first page is enough to tell,
 * how much of the stock value the five biggest lines hold. The API pages the list by value, largest first, and reports
 * the totals for the whole shop, so the share is the first five rows of page one over `total_value`.
 */
@Composable
fun InventorySummary(page: InventoryPage, hasMore: Boolean) {
    val topShare = topShareOfTotal(page.items.map { it.value }, page.totalValue, hasMore, TOP_STOCK_COUNT)
    AppSurfaceCard(modifier = Modifier.testTag("rep_inventory_summary"), raised = true) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().padding(PosSpacing.inset).semantics(mergeDescendants = true) {}
        ) {
            ReportStatTrio(
                listOf(
                    ReportStat(stringResource(R.string.rep_inv_total_value), money(page.totalValue), emphasized = true),
                    ReportStat(stringResource(R.string.rep_inv_total_qty), formatQuantity(page.totalQuantity)),
                    ReportStat(stringResource(R.string.rep_inv_products), page.productCount.toString())
                )
            )
            if (topShare != null) {
                Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                    Text(
                        stringResource(R.string.rep_inv_top_share, TOP_STOCK_COUNT, sharePercent(topShare)),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ReportShareBar(topShare, Modifier.testTag("rep_inventory_top_bar"))
                }
            }
        }
    }
}

/** Small chip that adds the sold-out products to the list. */
@Composable
fun InventoryZeroChip(selected: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        selected = selected,
        onClick = { onChange(!selected) },
        label = { Text(stringResource(R.string.rep_inv_include_zero_chip)) },
        leadingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(PosSize.iconSmall)) }
        } else null,
        modifier = modifier
    )
}

/**
 * One product of the stock list: bold name with the SKU under it, value on the right, "Tồn 31 · giá vốn …" and a thin
 * bar of the line's share of the whole stock value. The low-stock badge is left out: the report API does not send the
 * alert threshold.
 */
@Composable
fun InventoryRow(item: InventoryItem, totalValue: Long, modifier: Modifier = Modifier) {
    val share = valueShare(item.value, totalValue)
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
        modifier = modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(vertical = PosSpacing.xs)
            .semantics(mergeDescendants = true) {}.testTag("rep_inv_${item.productId}")
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                item.sku?.takeIf { it.isNotBlank() }?.let {
                    Text(stringResource(R.string.rep_top_sku, it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                money(item.value).keepCurrencyTogether(),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            Text(
                stringResource(R.string.rep_inv_row_detail, formatQuantity(item.quantity), money(item.averageCost)).keepCurrencyTogether(),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                stringResource(R.string.rep_inv_row_share, sharePercent(share)),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ReportShareBar(share)
    }
}

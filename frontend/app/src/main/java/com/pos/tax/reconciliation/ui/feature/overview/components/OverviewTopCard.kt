package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import com.pos.tax.reconciliation.ui.feature.overview.topShares
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportRankRow
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStat
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.formatQuantity
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val TOP_SHOWN = 3

/** "Bán chạy": the best three products, each with name, quantity sold, revenue and a bar against the best one. */
@Composable
fun OverviewTopCard(top: ReportSection<List<TopProduct>>, onRetry: () -> Unit, onDetail: () -> Unit, modifier: Modifier = Modifier) {
    OverviewCard(stringResource(R.string.ov_top_title), tag = "ov_top", onDetail = onDetail, modifier = modifier) {
        OverviewSectionBody(top, onRetry) { items ->
            if (items.isEmpty()) {
                Text(
                    stringResource(R.string.ov_empty_period), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("ov_top_empty")
                )
            } else {
                val shown = items.take(TOP_SHOWN)
                val shares = topShares(shown)
                val description = stringResource(R.string.ov_top_desc, shown.size)
                Column(
                    verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = description }
                ) {
                    shown.forEachIndexed { index, item -> TopProductRow(index + 1, item, shares[index]) }
                }
            }
        }
    }
}

/** Compact rank row: position, name, quantity and revenue (the ranking) with a bar against the best one; no SKU, no profit. */
@Composable
private fun TopProductRow(rank: Int, item: TopProduct, share: Float) {
    ReportRankRow(
        position = rank, name = item.name, sku = null, share = share, compact = true,
        stats = listOf(
            ReportStat(stringResource(R.string.rep_rank_quantity), formatQuantity(item.quantity)),
            ReportStat(stringResource(R.string.rep_rank_revenue), money(item.revenue), emphasized = true)
        )
    )
}

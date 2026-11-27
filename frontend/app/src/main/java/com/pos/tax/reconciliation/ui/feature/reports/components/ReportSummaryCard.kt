package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Total card of a tab: a caption, the main figure (shrinks instead of overflowing) and one label/value row per extra
 * figure. Stacked rows, not columns, so large numbers fit at 360dp.
 */
@Composable
fun ReportSummaryCard(
    caption: String,
    hero: String,
    heroColor: Color,
    rows: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    AppSurfaceCard(modifier = modifier, raised = true) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
            modifier = Modifier.fillMaxWidth().padding(PosSpacing.l).semantics(mergeDescendants = true) {}
        ) {
            Text(caption, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyText(hero, MoneyTextStyles.large(), heroColor, autoSize = true)
            rows.forEach { (label, value) -> ReportStatRow(label, value) }
        }
    }
}

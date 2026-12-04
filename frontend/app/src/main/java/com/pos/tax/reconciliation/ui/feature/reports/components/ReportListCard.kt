package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * One entry of a report list in its own card, so entries never run into each other. The gap between cards comes from
 * the list ([PosSpacing.card]); inside the card the content has [PosSpacing.l] on the sides and [PosSpacing.m] above
 * and below. With [onClick] the whole card is a button.
 */
@Composable
fun ReportListCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    AppSurfaceCard(modifier = modifier, onClick = onClick) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin)
                .padding(horizontal = PosSpacing.l, vertical = PosSpacing.m)
                .semantics(mergeDescendants = true) {},
            content = content
        )
    }
}

/**
 * The standard entry of a report list: the name and the one figure that matters on the first line, one muted line
 * of details under it ([secondary], at most two lines) and an optional [share] bar. Everything else belongs on the
 * detail screen. [leading] (for example a rank badge) sits to the left of all of it.
 */
@Composable
fun ReportListRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    secondary: String? = null,
    valueColor: Color = Color.Unspecified,
    share: Float? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    ReportListCard(modifier = modifier, onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.Top) {
            leading?.invoke()
            Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.Top) {
                    Text(
                        title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    Text(
                        value.keepCurrencyTogether(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        color = valueColor, textAlign = TextAlign.End
                    )
                }
                if (!secondary.isNullOrBlank()) {
                    Text(
                        secondary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                if (share != null) ReportShareBar(share, Modifier.padding(top = PosSpacing.xs))
            }
        }
    }
}

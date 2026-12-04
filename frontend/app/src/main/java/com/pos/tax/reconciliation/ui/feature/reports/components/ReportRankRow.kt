package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val MIN_SHARE = 0.01f

/** One labelled figure of a [ReportStatTrio]; [emphasized] marks the figure the list is ranked by. */
data class ReportStat(val label: String, val value: String, val emphasized: Boolean = false)

/** Two or three small columns, each with its label above the value; equal widths so the columns line up row to row. */
@Composable
fun ReportStatTrio(stats: List<ReportStat>, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = modifier.fillMaxWidth()) {
        stats.forEach { stat ->
            Column(Modifier.weight(1f)) {
                Text(
                    stat.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    stat.value.keepCurrencyTogether(), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (stat.emphasized) FontWeight.Bold else FontWeight.Normal,
                    color = if (stat.emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Thin rounded bar for a share (0f..1f) with a faint track and no end dot; a non-zero share never shrinks below a sliver. */
@Composable
fun ReportShareBar(
    share: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val shown = if (share <= 0f) 0f else share.coerceIn(MIN_SHARE, 1f)
    Box(modifier.fillMaxWidth().height(PosSize.reportShareBar).clip(CircleShape).background(trackColor)) {
        if (shown > 0f) Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(color, CircleShape))
    }
}

/**
 * A ranked line. Full version (report screens): its own card with the position badge, the name, the figure the list is
 * ranked by on the right (the [stats] entry marked `emphasized`), one muted line with the SKU and the other figures, and
 * the [share] bar. [shareText] and the other labelled figures stay on the product's detail screen. [compact] (Overview)
 * is a light row inside the card around it: badge, name, ranked figure and the bar. With [onClick] the whole row is a
 * button. Read aloud as one sentence ("Hạng 1, name. Số lượng 19, Doanh thu ...").
 */
@Composable
fun ReportRankRow(
    position: Int,
    name: String,
    sku: String?,
    stats: List<ReportStat>,
    share: Float,
    modifier: Modifier = Modifier,
    shareText: String? = null,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val statsText = stats.map { stringResource(R.string.rep_stat_pair, it.label, it.value) }.joinToString(", ")
    val description = stringResource(R.string.rep_rank_row_desc, position, name, statsText)
    val main = stats.firstOrNull { it.emphasized } ?: stats.firstOrNull()
    if (!compact) {
        val others = stats.filter { it !== main }.map { stringResource(R.string.rep_stat_pair, it.label, it.value) }
        val skuText = sku?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.rep_top_sku, it) }
        ReportListRow(
            title = name, value = main?.value.orEmpty(),
            secondary = (listOfNotNull(skuText) + others).joinToString(" · ").takeIf { it.isNotBlank() },
            share = share, leading = { RankBadge(position) }, onClick = onClick,
            modifier = modifier.semantics { contentDescription = description }
        )
        return
    }
    val rowModifier = modifier.fillMaxWidth()
        .heightIn(min = PosSize.rowMin)
        .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
        .padding(vertical = PosSpacing.xs)
        .semantics(mergeDescendants = true) { contentDescription = description }
    Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = rowModifier) {
        RankBadge(position)
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                main?.let { Text(it.value.keepCurrencyTogether(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            }
            ReportShareBar(share)
        }
    }
}

/** Three distinct theme tones for the first three places, neutral from the fourth. */
@Composable
private fun RankBadge(position: Int) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (position) {
        1 -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        2 -> scheme.primaryContainer to scheme.onPrimaryContainer
        3 -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(PosSize.reportRankBadge).background(container, CircleShape)) {
        Text(position.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = content)
    }
}

package com.pos.tax.reconciliation.ui.feature.reconciliation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.formatBalance
import com.pos.tax.reconciliation.domain.model.reconciliation.AccountBalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.SkeletonRows
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconLoadError
import com.pos.tax.reconciliation.ui.feature.reconciliation.statusSegmentFractions
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Summary of M10: one status card (segmented bar and four labelled counts), the money still waiting for a decision, a
 * tappable chip for unverified payments and one warning card per bank account whose statement balance differs from the
 * book balance. Shows a skeleton first, then an inline error with retry when the first load fails (a later failed reload
 * keeps the numbers on screen).
 */
@Composable
fun ReconSummaryStrip(
    dashboard: ReconDashboard?,
    loading: Boolean,
    error: ReconLoadError?,
    onRetry: () -> Unit,
    onOpenUnverified: () -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        dashboard != null -> SummaryContent(dashboard, onOpenUnverified, modifier)
        error != null -> ReconInlineError(error, onRetry, modifier.testTag("recon_summary_error"), title = stringResource(R.string.m10_rec_summary_error))
        loading -> SkeletonRows(2, modifier, tag = "recon_summary_skeleton", description = stringResource(R.string.m10_rec_summary_loading))
    }
}

@Composable
private fun SummaryContent(dashboard: ReconDashboard, onOpenUnverified: () -> Unit, modifier: Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.card), modifier = modifier.testTag("recon_summary")) {
        StatusCard(dashboard)
        PendingCard(dashboard, onOpenUnverified)
        dashboard.mismatchedAccounts.forEach { MismatchCard(it) }
    }
}

private data class StatusPart(val labelRes: Int, val count: Int, val tone: ChipTone)

/** One card: segmented bar (rounded, share by count) and four labels with dot, name and count. Neutral bar when empty. */
@Composable
private fun StatusCard(dashboard: ReconDashboard) {
    val parts = listOf(
        StatusPart(R.string.m10_rec_count_matched, dashboard.countOf(ReconResult.MATCHED, ReconResult.MANUAL_CONFIRMED), ChipTone.Success),
        StatusPart(R.string.m10_rec_count_underpaid, dashboard.countOf(ReconResult.UNDERPAID), ChipTone.Warning),
        StatusPart(R.string.m10_rec_count_overpaid, dashboard.countOf(ReconResult.OVERPAID), ChipTone.Info),
        StatusPart(R.string.m10_rec_count_unmatched, dashboard.countOf(ReconResult.UNMATCHED), ChipTone.Error)
    )
    val fractions = statusSegmentFractions(parts.map { it.count })
    val empty = parts.all { it.count == 0 }
    AppSurfaceCard(Modifier.fillMaxWidth().testTag("recon_status_card")) {
        Column(Modifier.padding(PosSpacing.inset), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            if (empty) {
                Box(
                    Modifier.fillMaxWidth().height(PosSize.reconStatusBar).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                )
                Text(
                    stringResource(R.string.m10_rec_status_no_data),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs / 2), modifier = Modifier.fillMaxWidth().height(PosSize.reconStatusBar)) {
                    parts.forEachIndexed { i, part ->
                        if (fractions[i] > 0f) {
                            Box(
                                Modifier.weight(fractions[i]).height(PosSize.reconStatusBar).clip(CircleShape)
                                    .background(statusTone(part.tone).accent)
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.fillMaxWidth()) {
                StatusLegend(parts[0], Modifier.weight(1f))
                StatusLegend(parts[1], Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.fillMaxWidth()) {
                StatusLegend(parts[2], Modifier.weight(1f))
                StatusLegend(parts[3], Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatusLegend(part: StatusPart, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier.semantics(mergeDescendants = true) {}
    ) {
        Box(Modifier.size(PosSize.reportLegendDot).clip(CircleShape).background(statusTone(part.tone).accent))
        Text(
            stringResource(part.labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false)
        )
        Text(part.count.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

/** Pending amount as the focus, the number of items beside the title, and (only when above zero) the unverified chip. */
@Composable
private fun PendingCard(dashboard: ReconDashboard, onOpenUnverified: () -> Unit) {
    AppSurfaceCard(Modifier.fillMaxWidth().testTag("recon_pending_card")) {
        Column(Modifier.padding(PosSpacing.inset), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                Text(stringResource(R.string.m10_rec_pending_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.m10_rec_pending_count, dashboard.pendingCount), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(MoneyInput.format(dashboard.pendingAmount), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (dashboard.unverifiedPaymentCount > 0) UnverifiedChip(dashboard.unverifiedPaymentCount, onOpenUnverified)
        }
    }
}

/** Yellow tappable chip (at least 48dp tall) that opens the "Chưa xác minh" tab. */
@Composable
private fun UnverifiedChip(count: Int, onClick: () -> Unit) {
    val colors = statusTone(ChipTone.Warning)
    Surface(
        color = colors.container,
        shape = RoundedCornerShape(PosRadius.tile),
        modifier = Modifier.heightIn(min = PosSize.touch).clip(RoundedCornerShape(PosRadius.tile))
            .clickable(role = Role.Button, onClick = onClick).testTag("recon_unverified_chip")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.padding(horizontal = PosSpacing.m)
        ) {
            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = colors.onContainer, modifier = Modifier.size(PosSize.iconSmall))
            Text(
                stringResource(R.string.m10_rec_unverified_line, count),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.onContainer,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = colors.onContainer, modifier = Modifier.size(PosSize.iconSmall))
        }
    }
}

/** Warning card: book balance, statement balance and the difference of one account. */
@Composable
private fun MismatchCard(account: AccountBalanceCheck) {
    val colors = statusTone(ChipTone.Warning)
    Surface(color = colors.container, shape = RoundedCornerShape(PosRadius.card), modifier = Modifier.fillMaxWidth().testTag("recon_mismatch_card")) {
        Column(Modifier.padding(PosSpacing.inset), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = colors.onContainer)
                Text(
                    stringResource(R.string.m10_rec_mismatch_title, account.accountName),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.onContainer
                )
            }
            MismatchLine(R.string.m10_rec_mismatch_book, MoneyInput.format(account.bookBalance), colors.onContainer)
            account.statementBalance?.let { MismatchLine(R.string.m10_rec_mismatch_statement, MoneyInput.format(it), colors.onContainer) }
            account.difference?.let { MismatchLine(R.string.m10_rec_mismatch_diff, formatBalance(it), colors.onContainer, bold = true) }
            Text(stringResource(R.string.m10_rec_mismatch_hint), style = MaterialTheme.typography.bodySmall, color = colors.onContainer)
        }
    }
}

@Composable
private fun MismatchLine(labelRes: Int, value: String, color: Color, bold: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}

package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.overview.AttentionItem
import com.pos.tax.reconciliation.ui.feature.overview.AttentionKind
import com.pos.tax.reconciliation.ui.feature.overview.AttentionSeverity
import com.pos.tax.reconciliation.ui.feature.overview.OverviewTarget
import com.pos.tax.reconciliation.ui.feature.overview.severity
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.successContent
import com.pos.tax.reconciliation.ui.theme.warningContent

private const val WARNING_TILE_ALPHA = 0.16f

@StringRes
private fun labelRes(kind: AttentionKind): Int = when (kind) {
    AttentionKind.PendingInvoices -> R.string.ov_att_pending
    AttentionKind.Unreconciled -> R.string.ov_att_unreconciled
    AttentionKind.FailedEinvoice -> R.string.ov_att_einvoice
    AttentionKind.LowStock -> R.string.ov_att_low_stock
    AttentionKind.NearExpiry -> R.string.ov_att_near_expiry
    AttentionKind.OverdueDebt -> R.string.ov_att_debt
}

private fun iconOf(kind: AttentionKind): ImageVector = when (kind) {
    AttentionKind.PendingInvoices -> Icons.Default.HourglassTop
    AttentionKind.Unreconciled -> Icons.Default.SyncProblem
    AttentionKind.FailedEinvoice -> Icons.Default.ErrorOutline
    AttentionKind.LowStock -> Icons.Default.Inventory2
    AttentionKind.NearExpiry -> Icons.Default.EventBusy
    AttentionKind.OverdueDebt -> Icons.Default.MenuBook
}

/**
 * "Cần xử lý" strip right under the period chips: one chip per warning above zero in a row that scrolls sideways (red for
 * failures and overdue debt, yellow for the rest; the icon and the number carry the meaning, not the color alone), or one
 * calm line when there is nothing to do. A chip leads to where the work is done; without the permission it is only shown.
 */
@Composable
fun OverviewAttentionStrip(items: List<AttentionItem>, onOpen: (OverviewTarget) -> Unit, modifier: Modifier = Modifier) {
    if (items.isEmpty()) {
        AllGoodLine(modifier)
        return
    }
    val description = stringResource(R.string.ov_attention_desc)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        contentPadding = PaddingValues(horizontal = PosSpacing.l),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = description }.testTag("ov_attention")
    ) {
        items(items, key = { it.kind.name }) { AttentionChip(it, onOpen) }
    }
}

@Composable
private fun AttentionChip(item: AttentionItem, onOpen: (OverviewTarget) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val warn = warningContent()
    val (container, iconColor) = when (item.kind.severity()) {
        AttentionSeverity.Error -> scheme.errorContainer to scheme.onErrorContainer
        AttentionSeverity.Warning -> warn.copy(alpha = WARNING_TILE_ALPHA) to warn
    }
    val textColor = if (item.kind.severity() == AttentionSeverity.Error) scheme.onErrorContainer else scheme.onSurface
    val label = stringResource(labelRes(item.kind), item.count)
    val spoken = item.amount?.let { "$label. ${stringResource(R.string.ov_att_debt_total, money(it))}" } ?: label
    val body: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.padding(horizontal = PosSpacing.m).semantics(mergeDescendants = true) { contentDescription = spoken }
        ) {
            Icon(iconOf(item.kind), contentDescription = null, tint = iconColor, modifier = Modifier.size(PosSize.iconSmall))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = textColor, maxLines = 1)
        }
    }
    val modifier = Modifier.heightIn(min = PosSize.touch).testTag("ov_att_${item.kind.name}")
    val target = item.target
    if (target != null) {
        Surface(onClick = { onOpen(target) }, shape = CircleShape, color = container, modifier = modifier) { Centered(body) }
    } else {
        Surface(shape = CircleShape, color = container, modifier = modifier) { Centered(body) }
    }
}

/** Keeps the chip content vertically centered inside the 48dp touch height. */
@Composable
private fun Centered(content: @Composable () -> Unit) {
    Row(Modifier.heightIn(min = PosSize.touch), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
private fun AllGoodLine(modifier: Modifier) {
    val tone: Color = successContent()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier.fillMaxWidth().padding(horizontal = PosSpacing.l).semantics(mergeDescendants = true) {}.testTag("ov_all_good")
    ) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = tone, modifier = Modifier.size(PosSize.iconSmall))
        Text(stringResource(R.string.ov_all_good_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

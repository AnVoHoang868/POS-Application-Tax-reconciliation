package com.pos.tax.reconciliation.ui.feature.reconciliation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.feature.reconciliation.resultIcon
import com.pos.tax.reconciliation.ui.feature.reconciliation.resultLabelRes
import com.pos.tax.reconciliation.ui.feature.reconciliation.rowTone
import com.pos.tax.reconciliation.ui.feature.reconciliation.unverifiedWaitTone
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Round icon badge colored by [tone]. [description] (the result name) is read by screen readers, so color is never the only cue. */
@Composable
private fun RowBadge(icon: ImageVector, tone: ChipTone, description: String?) {
    val colors = statusTone(tone)
    Box(
        Modifier.size(PosSize.reconRowIcon).clip(CircleShape).background(colors.container),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = colors.onContainer, modifier = Modifier.size(PosSize.iconSmall + PosSpacing.xs))
    }
}

/**
 * One bank line, no border (white space separates rows, min 72dp): round result icon, one-line description and bold
 * amount, then Vietnam time and a small processing-status chip. The whole row opens the detail.
 */
@Composable
fun BankTransactionRow(item: BankTransaction, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val rec = item.reconciliation
    val isDebit = item.transactionType.equals("DEBIT", ignoreCase = true)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = modifier.fillMaxWidth().heightIn(min = PosSize.reconRowMin)
            .clip(RoundedCornerShape(PosRadius.tile))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = PosSpacing.s, vertical = PosSpacing.s)
            .testTag("recon_row_${item.id}")
    ) {
        RowBadge(
            resultIcon(rec?.result, isDebit), rowTone(rec?.result, isDebit),
            stringResource(if (isDebit) R.string.m10_rec_row_debit else resultLabelRes(rec?.result))
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(
                    item.description?.takeIf { it.isNotBlank() } ?: stringResource(R.string.m10_rec_row_no_description),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Text(
                    MoneyInput.format(item.amount),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(
                    VnTime.formatDateTime(item.transactionTime),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                if (rec != null) {
                    val resolved = rec.status == ProcessingStatus.RESOLVED
                    AppStatusChip(
                        stringResource(if (resolved) R.string.m10_rec_row_status_resolved else R.string.m10_rec_row_status_unhandled),
                        if (resolved) ChipTone.Success else ChipTone.Warning,
                        accessible = true
                    )
                }
            }
        }
    }
}

/**
 * A manually confirmed payment still waiting for the money to appear on a statement. Same style as the bank row; not
 * tappable (no detail API). The waiting time is colored by [unverifiedWaitTone] and always written out.
 */
@Composable
fun UnverifiedPaymentRow(item: UnverifiedPayment, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = modifier.fillMaxWidth().heightIn(min = PosSize.reconRowMin)
            .clip(RoundedCornerShape(PosRadius.tile))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = PosSpacing.s, vertical = PosSpacing.s)
            .testTag("recon_unverified_${item.paymentId}")
    ) {
        RowBadge(Icons.Default.ReceiptLong, ChipTone.Warning, null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(
                    stringResource(R.string.m10_rec_row_invoice, item.invoiceCode),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Text(MoneyInput.format(item.paymentAmount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Text(item.accountName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(
                    VnTime.formatDateTime(item.confirmedAt),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                AppStatusChip(stringResource(R.string.m10_rec_row_waited_hours, item.hoursWaiting), unverifiedWaitTone(item.hoursWaiting), accessible = true)
            }
        }
    }
}

/** Footer of a list: a spinner while the next page loads, or a retry button when it failed. */
@Composable
fun ReconListFooter(isLoadingMore: Boolean, hasError: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    when {
        isLoadingMore -> Row(
            horizontalArrangement = Arrangement.Center, modifier = modifier.fillMaxWidth().padding(PosSpacing.m).testTag("recon_loading_more")
        ) { CircularProgressIndicator(Modifier.padding(PosSpacing.xs)) }
        hasError -> Row(horizontalArrangement = Arrangement.Center, modifier = modifier.fillMaxWidth()) {
            RetryButton(stringResource(R.string.m10_rec_retry), onRetry)
        }
    }
}

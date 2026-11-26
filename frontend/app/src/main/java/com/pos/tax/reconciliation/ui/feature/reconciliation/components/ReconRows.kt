package com.pos.tax.reconciliation.ui.feature.reconciliation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.feature.reconciliation.actionLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** One bank line: amount, result chip, time in Vietnam time, transfer content (2 lines at most). The whole card opens the detail. */
@Composable
fun BankTransactionRow(item: BankTransaction, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val rec = item.reconciliation
    AppSurfaceCard(modifier = modifier.fillMaxWidth().testTag("recon_row_${item.id}"), onClick = onClick) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(horizontal = PosSpacing.l, vertical = PosSpacing.m)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(
                    MoneyInput.format(item.amount),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                ReconResultChip(rec?.result)
            }
            Text(VnTime.formatDateTime(item.transactionTime), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                item.description?.takeIf { it.isNotBlank() } ?: stringResource(R.string.m10_rec_row_no_description),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            val action = rec?.resolutionAction
            if (rec != null && rec.status == ProcessingStatus.RESOLVED && action != null) {
                Text(
                    stringResource(R.string.m10_rec_row_resolved_by, stringResource(actionLabelRes(action))),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** A manually confirmed payment still waiting for the money to appear on a statement. Not tappable (no detail API). */
@Composable
fun UnverifiedPaymentRow(item: UnverifiedPayment, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth().testTag("recon_unverified_${item.paymentId}")) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(horizontal = PosSpacing.l, vertical = PosSpacing.m)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(
                    MoneyInput.format(item.paymentAmount),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                AppStatusChip(stringResource(R.string.m10_rec_row_waiting_hours, item.hoursWaiting), ChipTone.Warning, accessible = true)
            }
            Text(stringResource(R.string.m10_rec_row_invoice, item.invoiceCode), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(item.accountName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(VnTime.formatDateTime(item.confirmedAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            item.confirmedByName?.takeIf { it.isNotBlank() }?.let {
                Text(stringResource(R.string.m10_rec_row_confirmed_by, it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

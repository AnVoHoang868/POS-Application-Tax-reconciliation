package com.pos.tax.reconciliation.ui.feature.reconciliation.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.core.util.formatBalance
import com.pos.tax.reconciliation.domain.model.reconciliation.PaymentBrief
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.Reconciliation
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.actionLabelRes
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconLabelValueRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.components.ReconResultChip
import com.pos.tax.reconciliation.ui.feature.reconciliation.reasonLabelRes
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Amount, result chip, time and the full transfer content. */
@Composable
fun DetailHeader(detail: ReconDetail, modifier: Modifier = Modifier) {
    val txn = detail.transaction
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = modifier.fillMaxWidth().testTag("recon_detail_header")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(MoneyInput.format(txn.amount), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            ReconResultChip(txn.reconciliation?.result)
        }
        Text(
            stringResource(R.string.m10_rec_detail_time, VnTime.formatDateTime(txn.transactionTime)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        txn.description?.takeIf { it.isNotBlank() }?.let {
            Text(stringResource(R.string.m10_rec_detail_description), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Book amount (the order) against the bank amount, and the difference. */
@Composable
fun AmountComparisonCard(rec: Reconciliation, modifier: Modifier = Modifier) {
    SectionCard(stringResource(R.string.m10_rec_detail_amounts), modifier.testTag("recon_detail_amounts")) {
        ReconLabelValueRow(stringResource(R.string.m10_rec_detail_expected), MoneyInput.format(rec.expectedAmount))
        ReconLabelValueRow(stringResource(R.string.m10_rec_detail_actual), MoneyInput.format(rec.actualAmount))
        ReconLabelValueRow(stringResource(R.string.m10_rec_detail_difference), formatBalance(rec.differenceAmount), emphasis = true)
    }
}

/** The payment this line is attached to (order code, amount, transfer code), or a note when there is none. */
@Composable
fun PaymentCard(payment: PaymentBrief?, modifier: Modifier = Modifier) {
    SectionCard(stringResource(R.string.m10_rec_detail_payment), modifier.testTag("recon_detail_payment")) {
        if (payment == null) {
            Text(stringResource(R.string.m10_rec_detail_no_payment), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(stringResource(R.string.m10_rec_detail_payment_invoice, payment.invoiceCode), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.m10_rec_detail_payment_amount, MoneyInput.format(payment.paymentAmount)), style = MaterialTheme.typography.bodyMedium)
            payment.transferCode?.takeIf { it.isNotBlank() }?.let {
                Text(stringResource(R.string.m10_rec_detail_transfer_code, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Operation history of a handled line: what was done, why, the note and when. */
@Composable
fun HistoryCard(rec: Reconciliation, modifier: Modifier = Modifier) {
    SectionCard(stringResource(R.string.m10_rec_detail_history), modifier.testTag("recon_detail_history")) {
        rec.resolutionAction?.let { Text(stringResource(R.string.m10_rec_detail_history_action, stringResource(actionLabelRes(it))), style = MaterialTheme.typography.bodyMedium) }
        rec.nonRevenueReason?.let { Text(stringResource(R.string.m10_rec_detail_history_reason, stringResource(reasonLabelRes(it))), style = MaterialTheme.typography.bodyMedium) }
        rec.resolutionNote?.takeIf { it.isNotBlank() }?.let { Text(stringResource(R.string.m10_rec_detail_history_note, it), style = MaterialTheme.typography.bodyMedium) }
        rec.processedAt?.let {
            Text(
                stringResource(R.string.m10_rec_detail_history_time, VnTime.formatDateTime(it)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.reports.components.invoices

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.SkeletonRows
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.feature.pos.labelRes
import com.pos.tax.reconciliation.ui.feature.pos.tone
import com.pos.tax.reconciliation.ui.feature.reports.InvoiceListState
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportEmpty
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportErrorBlock
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportListFooter
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val SKELETON_ROWS = 4

/**
 * The completed invoices behind a report figure, shared by the revenue screen and the product drill-down: skeleton on
 * the first load, blocking error with its way out, the empty hint ([emptyMessage]) or the rows (newest first) with the
 * paging footer. A tap on a row calls [onOpen] with the invoice id.
 */
fun LazyListScope.invoiceItems(
    state: InvoiceListState,
    emptyMessage: @Composable () -> String,
    onRetry: () -> Unit,
    onPickRange: () -> Unit,
    onOpen: (String) -> Unit
) {
    when {
        state.error != null -> item(key = "inv_error") {
            ReportErrorBlock(state.error, onRetry, onPickRange, Modifier.testTag("rep_error_invoices"))
        }
        state.isInitial -> item(key = "inv_loading") {
            SkeletonRows(SKELETON_ROWS, tag = "rep_loading_invoices", description = stringResource(R.string.rep_loading))
        }
        state.isEmpty -> item(key = "inv_empty") {
            ReportEmpty(R.string.rep_inv_empty_title, emptyMessage(), Modifier.testTag("rep_empty_invoices"))
        }
        else -> {
            items(state.items, key = { "inv_${it.id}" }) { invoice ->
                InvoiceRow(invoice, onClick = { onOpen(invoice.id) })
            }
            item(key = "inv_footer") { ReportListFooter(state.isLoadingMore, state.moreFailed, onRetry) }
        }
    }
}

/** Code and amount on the first line; time (Vietnam), customer and the status label on the second. */
@Composable
private fun InvoiceRow(invoice: InvoiceSummary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val customer = invoice.customerName ?: stringResource(R.string.pos_customer_anonymous)
    val time = VnTime.formatDateTime(invoice.completedAt ?: invoice.createdTime)
    Column(modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin)
                .clickable(role = Role.Button, onClick = onClick).padding(vertical = PosSpacing.s)
                .semantics(mergeDescendants = true) {}.testTag("rep_invoice_${invoice.id}")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                Text(
                    invoice.code, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Text(
                    money(invoice.paymentAmount).keepCurrencyTogether(),
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.End
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                Text(
                    listOf(time, customer).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                AppStatusChip(stringResource(invoice.status.labelRes()), invoice.status.tone(), accessible = true)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

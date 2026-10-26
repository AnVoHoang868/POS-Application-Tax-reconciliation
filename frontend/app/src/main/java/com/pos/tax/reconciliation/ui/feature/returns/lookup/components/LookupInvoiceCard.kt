package com.pos.tax.reconciliation.ui.feature.returns.lookup.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.returns.InvoiceReturnState
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/** Hóa đơn trong kết quả tra cứu. Hóa đơn còn phiếu chờ duyệt bị mờ và không chọn được. */
@Composable
internal fun LookupInvoiceCard(invoice: ReturnableInvoice, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val enabled = !invoice.hasPendingReturn
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = invoice.invoiceCode,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = CurrencyFormatter.formatVnd(invoice.paymentAmount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = listOfNotNull(
                    invoice.customerName ?: stringResource(R.string.pos_customer_anonymous),
                    IsoDate.formatDateTime(invoice.completedAt).takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                when (invoice.returnState) {
                    InvoiceReturnState.NONE -> AppStatusChip(stringResource(R.string.returns_lookup_state_none), ChipTone.Neutral)
                    InvoiceReturnState.PARTIAL -> AppStatusChip(stringResource(R.string.returns_lookup_state_partial), ChipTone.Info)
                    InvoiceReturnState.FULL -> AppStatusChip(stringResource(R.string.returns_lookup_state_full), ChipTone.Neutral)
                }
                if (invoice.fullReturnRequired) {
                    AppStatusChip(stringResource(R.string.returns_lookup_full_required), ChipTone.Warning)
                }
                if (invoice.hasPendingReturn) {
                    AppStatusChip(stringResource(R.string.returns_lookup_has_pending), ChipTone.Warning)
                }
            }
            if (invoice.hasPendingReturn) {
                Text(
                    text = stringResource(R.string.returns_lookup_pending_blocked),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

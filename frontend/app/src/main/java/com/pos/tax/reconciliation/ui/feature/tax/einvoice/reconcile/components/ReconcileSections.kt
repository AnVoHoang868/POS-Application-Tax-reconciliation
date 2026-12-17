package com.pos.tax.reconciliation.ui.feature.tax.einvoice.reconcile.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.MismatchItem
import com.pos.tax.reconciliation.domain.model.tax.ReconciliationReport
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.einvoiceTime
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.labelRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.providerAmountLabelRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.shortenMiddle
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.tone
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Thẻ tổng hợp quý: doanh thu POS, tổng hóa đơn điện tử đã phát hành và chênh lệch. Hai số sau là null khi danh sách bị
 * cắt: hiện "Chưa xác định" kèm cảnh báo, không tự tính.
 */
@Composable
fun ReconcileSummaryCard(report: ReconciliationReport, modifier: Modifier = Modifier) {
    val unknown = stringResource(R.string.m11_recon_unknown_total)
    AppSectionCard(title = stringResource(R.string.m11_recon_summary), icon = Icons.Default.CompareArrows, modifier = modifier, tonal = true) {
        AmountLine(stringResource(R.string.m11_recon_pos_revenue), formatTaxMoney(report.posRevenue, ""), "recon_pos")
        AmountLine(stringResource(R.string.m11_recon_einvoice_total), formatTaxMoney(report.einvoiceTotal, unknown), "recon_einvoice")
        AmountLine(stringResource(R.string.m11_recon_difference), formatTaxMoney(report.difference, unknown), "recon_difference")
        report.registeredSince?.let { since ->
            TaxAlertCard(ChipTone.Info, Icons.Default.Info, stringResource(R.string.m11_recon_since_registration, einvoiceTime(since)), modifier = Modifier.testTag("recon_since_registration"))
        }
        if (report.truncated) {
            TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_recon_truncated), modifier = Modifier.testTag("recon_truncated"))
        }
    }
}

/** Một dòng lệch: chip lý do (LATE_ISSUED là "Lập trễ"), mã hóa đơn bán hoặc mã nhà cung cấp, số tiền hai phía. */
@Composable
fun MismatchRow(item: MismatchItem, providerCode: String?, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth().testTag("recon_row").let { if (onOpen != null) it.clickable(onClick = onOpen) else it }) {
        Column(Modifier.padding(PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                Text(
                    item.invoiceCode ?: item.providerRef?.let { shortenMiddle(it) } ?: stringResource(R.string.m11_einv_unknown_code),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                )
                AppStatusChip(item.reason.labelRes(providerCode)?.let { stringResource(it) } ?: item.reasonCode, item.reason.tone(), accessible = true)
            }
            val none = stringResource(R.string.m11_recon_no_amount)
            AmountLine(stringResource(R.string.m11_recon_pos_amount), formatTaxMoney(item.posAmount, none), null)
            AmountLine(stringResource(providerAmountLabelRes(providerCode)), formatTaxMoney(item.providerAmount, none), null)
            if (onOpen != null) {
                Text(stringResource(R.string.m11_recon_open_einvoice), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun AmountLine(label: String, value: String, tag: String?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.Top) {
        val valueModifier = if (tag != null) Modifier.weight(1f).testTag(tag) else Modifier.weight(1f)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = valueModifier)
    }
}

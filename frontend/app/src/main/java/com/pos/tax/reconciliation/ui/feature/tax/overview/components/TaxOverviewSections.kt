package com.pos.tax.reconciliation.ui.feature.tax.overview.components

import com.pos.tax.reconciliation.ui.theme.PosSpacing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.Segment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.tax.QuarterEstimate
import com.pos.tax.reconciliation.domain.model.tax.TaxSummary
import com.pos.tax.reconciliation.domain.model.tax.toFillFraction
import com.pos.tax.reconciliation.domain.model.tax.toPercentText
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxEinvoiceChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxGroupChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxProgressBar
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles

/** Thẻ hero: doanh thu lũy kế, nhóm hiện tại và thanh tiến độ so với mốc miễn thuế và mốc tối đa. */
@Composable
fun TaxRevenueHeroCard(summary: TaxSummary, modifier: Modifier = Modifier) {
    val notComputed = stringResource(R.string.m11_value_not_computed)
    val q = summary.currentQuarter
    val desc = stringResource(
        R.string.m11_ov_desc,
        MoneyInput.format(summary.revenueCumulative),
        formatTaxMoney(q.vatPeriod, notComputed),
        formatTaxMoney(q.pitPeriod, notComputed)
    )
    AppSurfaceCard(modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = desc }, raised = true) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.m11_ov_revenue_cum, summary.throughQuarter),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            MoneyText(
                MoneyInput.format(summary.revenueCumulative),
                MoneyTextStyles.large(),
                MaterialTheme.colorScheme.onSurface,
                autoSize = true,
                minScale = 0.5f
            )
            TaxGroupChip(summary.revenueGroup)
            ThresholdLine(
                fraction = summary.exemptRatio.toFillFraction(),
                tone = ChipTone.Info,
                text = stringResource(
                    R.string.m11_ov_bar_exempt, summary.exemptRatio.toPercentText(), MoneyInput.format(summary.exemptThreshold)
                )
            )
            ThresholdLine(
                fraction = summary.pctMaxRatio.toFillFraction(),
                tone = ChipTone.Warning,
                text = stringResource(
                    R.string.m11_ov_bar_max, summary.pctMaxRatio.toPercentText(), MoneyInput.format(summary.pctMethodMax)
                )
            )
        }
    }
}

@Composable
private fun ThresholdLine(fraction: Float, tone: ChipTone, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
        TaxProgressBar(fraction, tone)
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Thuế ước tính quý hiện tại; số `null` hoặc quý chưa tính hiện "Chưa tính", không hiện 0. */
@Composable
fun TaxCurrentQuarterCard(summary: TaxSummary, modifier: Modifier = Modifier) {
    val q = summary.currentQuarter
    val notComputed = stringResource(R.string.m11_value_not_computed)
    AppSectionCard(
        title = stringResource(R.string.m11_ov_current_quarter, q.quarter),
        icon = Icons.Default.RequestQuote,
        modifier = modifier
    ) {
        if (q.partial) AppStatusChip(stringResource(R.string.m11_ov_partial), ChipTone.Warning)
        LabeledMoneyRow(stringResource(R.string.m11_ov_revenue_period), MoneyInput.format(q.revenuePeriod))
        LabeledMoneyRow(stringResource(R.string.m11_ov_vat), if (q.computed) formatTaxMoney(q.vatPeriod, notComputed) else notComputed)
        LabeledMoneyRow(stringResource(R.string.m11_ov_pit), if (q.computed) formatTaxMoney(q.pitPeriod, notComputed) else notComputed)
        Text(
            stringResource(R.string.m11_estimate_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LabeledMoneyRow(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        MoneyText(value, MoneyTextStyles.row(), MaterialTheme.colorScheme.onSurface, autoSize = true)
    }
}

/** Các quý trong năm (không chạm được): doanh thu, GTGT, TNCN lũy kế. */
@Composable
fun TaxQuartersCard(quarters: List<QuarterEstimate>, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_ov_quarters_title), icon = Icons.Default.Segment, modifier = modifier) {
        quarters.forEach { QuarterRow(it) }
    }
}

@Composable
private fun QuarterRow(q: QuarterEstimate) {
    val notComputed = stringResource(R.string.m11_value_not_computed)
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(stringResource(R.string.m11_ov_quarter_row, q.quarter), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (q.partial) AppStatusChip(stringResource(R.string.m11_ov_partial), ChipTone.Warning)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.fillMaxWidth()) {
            QuarterCell(stringResource(R.string.m11_list_revenue), MoneyInput.format(q.revenueCum), Modifier.weight(1f))
            QuarterCell(stringResource(R.string.m11_ov_vat), if (q.computed) formatTaxMoney(q.vatCum, notComputed) else notComputed, Modifier.weight(1f))
            QuarterCell(stringResource(R.string.m11_ov_pit), if (q.computed) formatTaxMoney(q.pitCum, notComputed) else notComputed, Modifier.weight(1f))
        }
    }
}

@Composable
private fun QuarterCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        MoneyText(value, MoneyTextStyles.small(), MaterialTheme.colorScheme.onSurface, autoSize = true)
    }
}

/** Hàng hóa đơn điện tử, chỉ hiển thị (chưa có nút xử lý). */
@Composable
fun TaxEinvoiceCard(summary: TaxSummary, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_ov_einvoice_title), icon = Icons.Default.Receipt, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            TaxEinvoiceChip(summary.einvoiceStatus)
            summary.einvoiceDeadline?.let {
                Text(stringResource(R.string.m11_einvoice_deadline, it.toDisplay()), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Khối "chặn": có doanh thu chưa tính được thuế; liệt kê tối đa 5 sản phẩm. */
@Composable
fun TaxBlockedBanner(summary: TaxSummary, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth(), tone = MaterialTheme.colorScheme.errorContainer) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(
                stringResource(R.string.m11_ov_blocked_banner),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            if (summary.unsupportedProducts.isNotEmpty()) {
                Text(
                    stringResource(R.string.m11_ov_unsupported_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                summary.unsupportedProducts.take(MAX_UNSUPPORTED_SHOWN).forEach { product ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                        Icon(Icons.Default.Inventory2, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                        Text(
                            stringResource(R.string.m11_ov_unsupported_item, product.name, product.industryCode),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                val more = summary.unsupportedProducts.size - MAX_UNSUPPORTED_SHOWN
                if (more > 0) {
                    Text(
                        stringResource(R.string.m11_ov_unsupported_more, more),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

private const val MAX_UNSUPPORTED_SHOWN = 5

/** Hàng lối tắt có mũi tên, cao tối thiểu 56dp. */
@Composable
fun TaxShortcutRow(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

val TaxProfileShortcutIcon get() = Icons.Default.FolderOpen
val TaxDeclarationsShortcutIcon get() = Icons.Default.Description

package com.pos.tax.reconciliation.ui.feature.tax.overview.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pos.tax.reconciliation.ui.theme.PosRadius
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.tax.QuarterEstimate
import com.pos.tax.reconciliation.domain.model.tax.TaxSummary
import com.pos.tax.reconciliation.domain.model.tax.toPercentText
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipSize
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.feature.tax.components.RowEmphasis
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxEinvoiceChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxGroupChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxHeroAmountCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxKeyValueRow
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxStat
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxStatPair
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxThresholdBar
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.components.isLargeFont
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Thẻ số nổi của S1: doanh thu lũy kế (32sp), nhóm hiện tại, và hai thanh mốc có vạch 100% (phần vượt mốc tô tông
 * cảnh báo). Tỉ lệ lấy nguyên từ máy chủ, ứng dụng không tự chia.
 */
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
    TaxHeroAmountCard(
        label = stringResource(R.string.m11_ov_revenue_cum, summary.throughQuarter),
        amount = MoneyInput.format(summary.revenueCumulative),
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = desc },
        chips = { TaxGroupChip(summary.revenueGroup, size = ChipSize.Large) }
    ) {
        ThresholdBar(
            ratio = summary.exemptRatio, tone = ChipTone.Info, overTone = ChipTone.Warning,
            labelRes = R.string.m11_ov_bar_exempt_label, threshold = summary.exemptThreshold, descRes = R.string.m11_ov_bar_exempt
        )
        ThresholdBar(
            ratio = summary.pctMaxRatio, tone = ChipTone.Warning, overTone = ChipTone.Error,
            labelRes = R.string.m11_ov_bar_max_label, threshold = summary.pctMethodMax, descRes = R.string.m11_ov_bar_max
        )
    }
}

@Composable
private fun ThresholdBar(ratio: java.math.BigDecimal, tone: ChipTone, overTone: ChipTone, labelRes: Int, threshold: Long, descRes: Int) {
    val percent = ratio.toPercentText()
    val money = MoneyInput.format(threshold)
    val desc = stringResource(descRes, percent, money)
    TaxThresholdBar(
        fraction = ratio.toFloat(),
        tone = tone,
        overTone = overTone,
        label = stringResource(labelRes),
        percentText = percent,
        supporting = stringResource(R.string.m11_ov_bar_milestone, money),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = desc }
    )
}

/**
 * Thuế ước tính quý hiện tại: hai ô chỉ số GTGT và TNCN (số `Chưa tính` khi quý chưa tính được, không hiện 0), dòng doanh
 * quý và ghi chú. Không tự cộng hai loại thuế.
 */
@Composable
fun TaxCurrentQuarterCard(summary: TaxSummary, modifier: Modifier = Modifier) {
    val q = summary.currentQuarter
    val notComputed = stringResource(R.string.m11_value_not_computed)
    AppSectionCard(
        title = stringResource(R.string.m11_ov_current_quarter, q.quarter),
        icon = Icons.Default.RequestQuote,
        modifier = modifier,
        tonal = true,
        trailing = if (q.partial) { { AppStatusChip(stringResource(R.string.m11_ov_partial), ChipTone.Warning, accessible = true) } } else null
    ) {
        TaxStatPair(
            TaxStat(Icons.Default.AccountBalance, stringResource(R.string.m11_ov_vat), if (q.computed) formatTaxMoney(q.vatPeriod, notComputed) else notComputed, ChipTone.Info),
            TaxStat(Icons.Default.Payments, stringResource(R.string.m11_ov_pit), if (q.computed) formatTaxMoney(q.pitPeriod, notComputed) else notComputed, ChipTone.Warning)
        )
        // Tổng VAT + TNCN do máy chủ cộng; chưa có (null) thì không tự cộng.
        q.totalPeriod?.let { total ->
            TaxKeyValueRow(stringResource(R.string.m11_ov_total_estimate), formatTaxMoney(total, notComputed), emphasis = RowEmphasis.Total)
        }
        TaxKeyValueRow(stringResource(R.string.m11_ov_revenue_period), MoneyInput.format(q.revenuePeriod), divider = false)
        Text(
            stringResource(R.string.m11_estimate_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Các quý trong năm dạng bảng: tiêu đề cột một lần, quý hiện tại có nền Info, quý chưa tính chữ mờ "Chưa tính".
 * Phông từ 130% trở lên chuyển mỗi quý thành khối xếp dọc.
 */
@Composable
fun TaxQuartersCard(quarters: List<QuarterEstimate>, currentQuarter: Int, modifier: Modifier = Modifier) {
    AppSectionCard(title = stringResource(R.string.m11_ov_quarters_title), icon = Icons.Default.Receipt, modifier = modifier, tonal = true) {
        val stacked = isLargeFont()
        if (!stacked) QuarterHeaderRow()
        Column {
            quarters.forEachIndexed { index, q ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (stacked) QuarterStacked(q, q.quarter == currentQuarter) else QuarterTableRow(q, q.quarter == currentQuarter)
            }
        }
    }
}

@Composable
private fun QuarterHeaderRow() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.m11_ov_col_period), style = MaterialTheme.typography.labelMedium, color = color, modifier = Modifier.width(PosSize.touch - PosSpacing.m))
        HeaderCell(R.string.m11_ov_col_revenue, Modifier.weight(1f), color)
        HeaderCell(R.string.m11_ov_vat, Modifier.weight(1f), color)
        HeaderCell(R.string.m11_ov_pit, Modifier.weight(1f), color)
    }
}

@Composable
private fun HeaderCell(res: Int, modifier: Modifier, color: androidx.compose.ui.graphics.Color) {
    Text(stringResource(res), style = MaterialTheme.typography.labelMedium, color = color, textAlign = TextAlign.End, modifier = modifier)
}

@Composable
private fun QuarterChip(number: Int, current: Boolean) {
    val tone = statusTone(if (current) ChipTone.Info else ChipTone.Neutral)
    Surface(shape = CircleShape, color = tone.container) {
        Text(
            number.toString(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = tone.onContainer,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = PosSpacing.m, vertical = PosSpacing.xs)
        )
    }
}

@Composable
private fun QuarterTableRow(q: QuarterEstimate, current: Boolean) {
    val dash = stringResource(R.string.m11_ov_not_computed_short)
    val rowModifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(vertical = PosSpacing.xs)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = rowModifier) {
        Box(Modifier.width(PosSize.touch - PosSpacing.m)) { QuarterChip(q.quarter, current) }
        MoneyCell(MoneyInput.format(q.revenueCum), Modifier.weight(1f), muted = !q.computed)
        MoneyCell(if (q.computed) formatTaxMoney(q.vatCum, dash) else dash, Modifier.weight(1f), muted = !q.computed)
        MoneyCell(if (q.computed) formatTaxMoney(q.pitCum, dash) else dash, Modifier.weight(1f), muted = !q.computed)
    }
}

@Composable
private fun MoneyCell(value: String, modifier: Modifier, muted: Boolean) {
    MoneyText(
        value,
        MoneyTextStyles.small(),
        if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
        autoSize = true,
        textAlign = TextAlign.End,
        fillWidth = true
    )
}

/** Phông lớn: mỗi quý một khối xếp dọc (chip quý rồi ba hàng nhãn-số). */
@Composable
private fun QuarterStacked(q: QuarterEstimate, current: Boolean) {
    val dash = stringResource(R.string.m11_ov_not_computed_short)
    Column(Modifier.padding(vertical = PosSpacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            QuarterChip(q.quarter, current)
            Text(stringResource(R.string.m11_ov_quarter_row, q.quarter), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        TaxKeyValueRow(stringResource(R.string.m11_ov_col_revenue), MoneyInput.format(q.revenueCum), divider = false)
        TaxKeyValueRow(stringResource(R.string.m11_ov_vat), if (q.computed) formatTaxMoney(q.vatCum, dash) else dash, divider = false)
        TaxKeyValueRow(stringResource(R.string.m11_ov_pit), if (q.computed) formatTaxMoney(q.pitCum, dash) else dash, divider = false)
    }
}

/** Hóa đơn điện tử: chip trạng thái và hạn đăng ký trên một hàng; chạm cả thẻ mở danh sách hóa đơn điện tử (E1). */
@Composable
fun TaxEinvoiceCard(summary: TaxSummary, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val tap = if (onClick == null) Modifier else Modifier.clip(RoundedCornerShape(PosRadius.card)).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
    AppSectionCard(title = stringResource(R.string.m11_ov_einvoice_title), icon = Icons.Default.Receipt, modifier = modifier.then(tap), tonal = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            TaxEinvoiceChip(summary.einvoiceStatus)
            summary.einvoiceDeadline?.let {
                Text(stringResource(R.string.m11_einvoice_deadline, it.toDisplay()), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Khối "chặn": có doanh thu chưa tính được thuế; liệt kê tối đa 5 sản phẩm bằng hàng có chấm tròn. */
@Composable
fun TaxBlockedBanner(summary: TaxSummary, modifier: Modifier = Modifier) {
    TaxAlertCard(
        tone = ChipTone.Error,
        icon = Icons.Default.Block,
        title = stringResource(R.string.m11_ov_blocked_title),
        message = stringResource(R.string.m11_ov_blocked_banner),
        modifier = modifier,
        extra = if (summary.unsupportedProducts.isEmpty()) null else {
            { UnsupportedList(summary) }
        }
    )
}

@Composable
private fun UnsupportedList(summary: TaxSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs), modifier = Modifier.padding(top = PosSpacing.xs)) {
        Text(stringResource(R.string.m11_ov_unsupported_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        summary.unsupportedProducts.take(MAX_UNSUPPORTED_SHOWN).forEach { product ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Box(Modifier.size(PosSpacing.s).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
                Text(
                    stringResource(R.string.m11_ov_unsupported_item, product.name, product.industryCode),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        val more = summary.unsupportedProducts.size - MAX_UNSUPPORTED_SHOWN
        if (more > 0) Text(stringResource(R.string.m11_ov_unsupported_more, more), style = MaterialTheme.typography.labelMedium)
    }
}

private const val MAX_UNSUPPORTED_SHOWN = 5

/** Hàng lối tắt: ô biểu tượng, tiêu đề, mô tả phụ tùy chọn và mũi tên; cao tối thiểu 56dp. */
@Composable
fun TaxShortcutRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null
) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).padding(horizontal = PosSpacing.l, vertical = PosSpacing.s)
        ) {
            AppIconTile(icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, size = PosSize.iconTileM)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


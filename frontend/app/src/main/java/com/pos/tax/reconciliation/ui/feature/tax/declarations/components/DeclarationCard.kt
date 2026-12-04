package com.pos.tax.reconciliation.ui.feature.tax.declarations.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.DeclarationItem
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxOverdueChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxSkeletonBlock
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxStatusChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxSupersededChip
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.components.isLargeFont
import com.pos.tax.reconciliation.ui.feature.tax.components.taxPeriodTitle
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Tông của vạch trái theo trạng thái; quá hạn (chưa nộp) thắng mọi trạng thái khác. */
internal fun cardTone(item: DeclarationItem, overdue: Boolean): ChipTone = when {
    overdue -> ChipTone.Error
    item.status == DeclarationStatus.DRAFT -> ChipTone.Warning
    item.status == DeclarationStatus.FINALIZED -> ChipTone.Info
    item.status == DeclarationStatus.SUBMITTED -> ChipTone.Success
    else -> ChipTone.Neutral
}

/**
 * Một tờ khai trong danh sách: vạch trái theo trạng thái, ô biểu tượng theo loại, tên kỳ và chip trạng thái, dòng phụ
 * (mẫu, bổ sung, hạn, QUÁ HẠN / BẢN CŨ) và số thuế phải nộp nổi nhất. Chạm được cả hàng. Bản cũ giữ chữ rõ (chỉ có chip).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeclarationCard(
    item: DeclarationItem,
    superseded: Boolean,
    today: VnDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val overdue = item.isOverdue(today)
    val tone = statusTone(cardTone(item, overdue))
    val neutral = statusTone(ChipTone.Neutral)
    AppSurfaceCard(
        modifier = modifier.fillMaxWidth(),
        tone = if (superseded) MaterialTheme.colorScheme.surfaceContainer else null,
        onClick = onClick
    ) {
        Row(Modifier.heightIn(min = PosSize.rowMin).fillMaxWidth()) {
            Box(Modifier.width(PosSize.accentBar).fillMaxHeight().background(tone.accent))
            Column(Modifier.weight(1f).padding(PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                    AppIconTile(typeIcon(item.periodType), neutral.container, neutral.onContainer, size = PosSize.iconTileM)
                    Text(
                        taxPeriodTitle(item),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TaxStatusChip(item.status)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
                    verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)
                ) {
                    Text(metaLine(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (overdue) TaxOverdueChip()
                    if (superseded) TaxSupersededChip()
                }
                AmountsRow(item)
            }
        }
    }
}

private fun typeIcon(type: TaxPeriodType) = when (type) {
    TaxPeriodType.QUARTER -> Icons.Default.Description
    TaxPeriodType.ANNUAL_NOTICE -> Icons.Default.EventNote
    TaxPeriodType.ANNUAL_SETTLEMENT -> Icons.Default.Calculate
}

/** "01/CNKD · Bổ sung lần 1 · Hạn 31/10/2026". */
@Composable
private fun metaLine(item: DeclarationItem): String {
    val parts = mutableListOf(item.formCode)
    val amendment = item.amendmentNo
    if (amendment != null && amendment > 0) parts += stringResource(R.string.m11_amendment_no, amendment)
    item.dueDate?.let { parts += stringResource(R.string.m11_list_due_short, it.toDisplay()) }
    return parts.filter { it.isNotBlank() }.joinToString(" · ")
}

/**
 * Số thuế nổi nhất: có `total_payable` của máy chủ thì là số lớn "Thuế phải nộp"; chưa có thì không tự cộng, hiện hai số
 * GTGT và TNCN cỡ vừa (quyết toán có nộp thừa thay GTGT bằng "Nộp thừa"). Doanh thu là dòng phụ nhỏ.
 */
@Composable
private fun AmountsRow(item: DeclarationItem) {
    val none = stringResource(R.string.m11_placeholder_none)
    val total = item.totalPayable
    val overpaid = item.pitOverpaid
    if (!item.payableKnown || total != null) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            Text(stringResource(R.string.m11_decl_total_payable), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyText(if (total == null) stringResource(R.string.m11_decl_payable_unknown) else formatTaxMoney(total, none), MoneyTextStyles.large(), MaterialTheme.colorScheme.onSurface, autoSize = true)
            Text(
                stringResource(R.string.m11_list_revenue) + ": " + formatTaxMoney(item.revenueTotal, none),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    val cells = buildList {
        if (item.periodType == TaxPeriodType.ANNUAL_SETTLEMENT && overpaid != null && overpaid > 0) {
            add(stringResource(R.string.m11_list_overpaid) to formatTaxMoney(overpaid, none))
        } else {
            add(stringResource(R.string.m11_list_vat) to formatTaxMoney(item.vatPayable, none))
        }
        add(stringResource(R.string.m11_list_pit) to formatTaxMoney(item.pitPayable, none))
    }
    val stacked = isLargeFont()
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
        if (stacked) {
            cells.forEach { (label, value) -> MoneyCell(label, value, Modifier.fillMaxWidth()) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                cells.forEach { (label, value) -> MoneyCell(label, value, Modifier.weight(1f)) }
            }
        }
        Text(
            stringResource(R.string.m11_list_revenue) + ": " + formatTaxMoney(item.revenueTotal, none),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MoneyCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        MoneyText(value, MoneyTextStyles.medium(), MaterialTheme.colorScheme.onSurface, autoSize = true, textAlign = TextAlign.Start)
    }
}

/** Khung xương đúng khuôn thẻ tờ khai: vạch trái, ô icon, hai dòng chữ, khối số; 4 thẻ. Nhãn đọc là "Đang tải". */
@Composable
fun DeclarationSkeleton(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.m11_loading)
    SkeletonScope {
        Column(
            modifier.androidxSemantics(loading),
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m)
        ) {
            repeat(SKELETON_CARDS) {
                Row(Modifier.fillMaxWidth()) {
                    TaxSkeletonBlock(SKELETON_CARD_HEIGHT, Modifier.fillMaxWidth(), PosRadius.card)
                }
            }
        }
    }
}

private val SKELETON_CARD_HEIGHT = 132.dp
private const val SKELETON_CARDS = 4

private fun Modifier.androidxSemantics(description: String): Modifier =
    this.then(Modifier.semantics { contentDescription = description }.testTag("tax_list_skeleton"))

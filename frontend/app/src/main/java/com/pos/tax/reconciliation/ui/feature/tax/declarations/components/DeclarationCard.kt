package com.pos.tax.reconciliation.ui.feature.tax.declarations.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.DeclarationItem
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxOverdueChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxStatusChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxSupersededChip
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.components.taxPeriodTitle
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Một tờ khai trong danh sách: tên kỳ, trạng thái, mẫu, hạn nộp và ba số. Cao tối thiểu 72dp, chạm được cả hàng. */
@Composable
fun DeclarationCard(
    item: DeclarationItem,
    superseded: Boolean,
    today: VnDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth().heightIn(min = 72.dp).alpha(if (superseded) 0.7f else 1f), onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(
                    taxPeriodTitle(item),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TaxStatusChip(item.status)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Text(item.formCode, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val amendment = item.amendmentNo
                if (amendment != null && amendment > 0) {
                    Text(
                        stringResource(R.string.m11_amendment_no, amendment),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (superseded) TaxSupersededChip()
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                item.dueDate?.let {
                    Text(stringResource(R.string.m11_list_due, it.toDisplay()), style = MaterialTheme.typography.bodyMedium)
                }
                if (item.isOverdue(today)) TaxOverdueChip()
            }
            AmountsRow(item)
        }
    }
}

/** Ba số: doanh thu, GTGT (hoặc "Nộp thừa" của quyết toán có nộp thừa), TNCN. */
@Composable
private fun AmountsRow(item: DeclarationItem) {
    val none = stringResource(R.string.m11_placeholder_none)
    val overpaid = item.pitOverpaid
    Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.fillMaxWidth()) {
        MoneyCell(stringResource(R.string.m11_list_revenue), formatTaxMoney(item.revenueTotal, none), Modifier.weight(1f))
        if (item.periodType == TaxPeriodType.ANNUAL_SETTLEMENT && overpaid != null && overpaid > 0) {
            MoneyCell(stringResource(R.string.m11_list_overpaid), formatTaxMoney(overpaid, none), Modifier.weight(1f))
        } else {
            MoneyCell(stringResource(R.string.m11_list_vat), formatTaxMoney(item.vatPayable, none), Modifier.weight(1f))
        }
        MoneyCell(stringResource(R.string.m11_list_pit), formatTaxMoney(item.pitPayable, none), Modifier.weight(1f))
    }
}

@Composable
private fun MoneyCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        MoneyText(value, MoneyTextStyles.small(), MaterialTheme.colorScheme.onSurface, autoSize = true)
    }
}

/** Khung xương khi đang tải trang đầu; nhãn đọc là "Đang tải". */
@Composable
fun DeclarationSkeleton(modifier: Modifier = Modifier) {
    SkeletonRows(count = 4, modifier = modifier, tag = "tax_list_skeleton", description = stringResource(R.string.m11_loading))
}

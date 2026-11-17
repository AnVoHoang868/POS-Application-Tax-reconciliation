package com.pos.tax.reconciliation.ui.feature.tax.declaration.components

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.QuarterResult
import com.pos.tax.reconciliation.domain.model.tax.Settlement
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.toPercentText
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.feature.tax.components.WARNING_EXPENSE_EXCEEDS
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.declaration.industryNameRes
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Một dòng chỉ tiêu: mã `[09]` bên trái, nhãn ở giữa (xuống dòng được), số tiền bên phải. Cao tối thiểu 48dp. */
@Composable
fun TaxLineRow(code: String?, label: String, value: String, modifier: Modifier = Modifier, bold: Boolean = false, note: String? = null) {
    Column(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = PosSpacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            if (code != null) {
                Text(code, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(46.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f)
            )
            MoneyText(
                value, MoneyTextStyles.small(), MaterialTheme.colorScheme.onSurface,
                autoSize = true, textAlign = TextAlign.End, modifier = Modifier.width(120.dp)
            )
        }
        if (note != null) {
            Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Hàng tiêu đề gập được, cao tối thiểu 48dp; trạng thái mở nhớ qua xoay màn hình. */
@Composable
private fun CollapsibleHeader(title: String, expanded: Boolean, onToggle: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onToggle)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing?.invoke()
        Icon(
            if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = stringResource(if (expanded) R.string.m11_decl_collapse else R.string.m11_decl_expand)
        )
    }
}

/** Bảng chỉ tiêu quyết toán [09] đến [20] (mẫu 02/CNKD-TNCN-QTT); các chỉ tiêu chưa làm ở v1 không hiển thị. */
@Composable
fun SettlementLinesCard(d: TaxDeclaration, s: Settlement, modifier: Modifier = Modifier) {
    val dash = stringResource(R.string.m11_placeholder_none)
    val notEntered = stringResource(R.string.m11_value_not_entered)
    var groupsOpen by rememberSaveable { mutableStateOf(false) }
    val expenseExceeds = d.warnings.any { it.code == WARNING_EXPENSE_EXCEEDS }
    AppSectionCard(stringResource(R.string.m11_decl_lines_title), Icons.Default.ListAlt, modifier) {
        Column {
            SettlementRow(R.string.m11_line_code_l09, R.string.m11_line_l09, formatTaxMoney(s.l09, dash), bold = true)
            SettlementRow(R.string.m11_line_code_l10, R.string.m11_line_l10, formatTaxMoney(s.l10, dash), bold = true)
            val groups = EXPENSE_GROUPS.filter { (s.l10Groups[it.key] ?: 0L) > 0L }
            if (groups.isNotEmpty()) {
                CollapsibleHeader(stringResource(R.string.m11_decl_groups_title), groupsOpen, { groupsOpen = !groupsOpen })
                if (groupsOpen) groups.forEach { g ->
                    SettlementRow(g.codeRes, g.labelRes, formatTaxMoney(s.l10Groups[g.key], dash))
                }
            }
            SettlementRow(R.string.m11_line_code_l11, R.string.m11_line_l11, formatTaxMoney(s.l11, dash))
            SettlementRow(R.string.m11_line_code_l12, R.string.m11_line_l12, s.l12.toPercentText())
            SettlementRow(
                R.string.m11_line_code_l13, R.string.m11_line_l13, formatTaxMoney(s.l13, dash),
                noteRes = if (expenseExceeds) R.string.m11_line_l13_zero_note else null
            )
            SettlementRow(R.string.m11_line_code_l13a, R.string.m11_line_l13a, formatTaxMoney(s.l13a, dash), noteRes = R.string.m11_line_l13a_note)
            SettlementRow(R.string.m11_line_code_l14, R.string.m11_line_l14, formatTaxMoney(s.l14, dash))
            SettlementRow(R.string.m11_line_code_l15, R.string.m11_line_l15, formatTaxMoney(s.l15, notEntered))
            SettlementRow(R.string.m11_line_code_l16, R.string.m11_line_l16, formatTaxMoney(s.l16, dash))
            SettlementRow(R.string.m11_line_code_l17, R.string.m11_line_l17, formatTaxMoney(s.l17, dash), bold = true)
            SettlementRow(R.string.m11_line_code_l18, R.string.m11_line_l18, formatTaxMoney(s.l18, dash))
            SettlementRow(R.string.m11_line_code_l19, R.string.m11_line_l19, formatTaxMoney(s.l19, dash))
            SettlementRow(R.string.m11_line_code_l20, R.string.m11_line_l20, formatTaxMoney(s.l20, dash))
        }
    }
}

@Composable
private fun SettlementRow(
    @StringRes codeRes: Int,
    @StringRes labelRes: Int,
    value: String,
    bold: Boolean = false,
    @StringRes noteRes: Int? = null
) {
    TaxLineRow(stringResource(codeRes), stringResource(labelRes), value, bold = bold, note = noteRes?.let { stringResource(it) })
}

/** Nhóm chi phí [10a] đến [10e]; khóa của máy chủ là A, B, C, D, DD, E. */
private class ExpenseGroup(val key: String, @StringRes val codeRes: Int, @StringRes val labelRes: Int)

private val EXPENSE_GROUPS = listOf(
    ExpenseGroup("A", R.string.m11_line_code_l10a, R.string.m11_line_l10a),
    ExpenseGroup("B", R.string.m11_line_code_l10b, R.string.m11_line_l10b),
    ExpenseGroup("C", R.string.m11_line_code_l10c, R.string.m11_line_l10c),
    ExpenseGroup("D", R.string.m11_line_code_l10d, R.string.m11_line_l10d),
    ExpenseGroup("DD", R.string.m11_line_code_l10dd, R.string.m11_line_l10dd),
    ExpenseGroup("E", R.string.m11_line_code_l10e, R.string.m11_line_l10e)
)

/** Tờ khai quý: mỗi quý một khối gập được (quý của tờ khai mở sẵn), kèm mục "Theo ngành". Chưa có mã cột 01/CNKD nên chỉ hiện nhãn. */
@Composable
fun QuarterBlocksCard(d: TaxDeclaration, modifier: Modifier = Modifier) {
    AppSectionCard(stringResource(R.string.m11_decl_lines_title), Icons.Default.ListAlt, modifier) {
        d.quarters.forEach { q -> QuarterBlock(d, q) }
        d.currentQuarter?.takeIf { it.lines.isNotEmpty() }?.let { IndustrySection(it) }
    }
}

@Composable
private fun QuarterBlock(d: TaxDeclaration, q: QuarterResult) {
    var open by rememberSaveable(q.quarter) { mutableStateOf(q.quarter == d.throughQuarter) }
    Column {
        CollapsibleHeader(
            title = stringResource(R.string.m11_decl_quarter_title, q.quarter),
            expanded = open,
            onToggle = { open = !open },
            trailing = if (q.partial) { { AppStatusChip(stringResource(R.string.m11_ov_partial), ChipTone.Warning) } } else null
        )
        if (!open) return
        if (!q.computed) {
            Text(
                stringResource(R.string.m11_decl_quarter_not_computed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }
        val dash = stringResource(R.string.m11_placeholder_none)
        fun money(v: Long?) = formatTaxMoney(v, dash)
        QuarterRow(R.string.m11_q_revenue_cum, money(q.revenueCum))
        QuarterRow(R.string.m11_q_revenue_period, money(q.revenuePeriod))
        QuarterRow(R.string.m11_q_vat_cum, money(q.vatCum))
        QuarterRow(R.string.m11_q_vat_period, money(q.vatPeriod))
        if (d.pitMethod == PitMethod.PROFIT_BASED) {
            QuarterRow(R.string.m11_q_prov_cum, money(q.provisionalCum))
            QuarterRow(R.string.m11_q_prov_period, money(q.provisionalPeriod))
            QuarterRow(R.string.m11_q_prov_reduced_cum, money(q.provisionalAfterReductionCum))
            QuarterRow(R.string.m11_q_prov_reduced_period, money(q.provisionalAfterReductionPeriod))
        } else {
            QuarterRow(R.string.m11_q_pit_cum, money(q.pitCum))
            QuarterRow(R.string.m11_q_pit_period, money(q.pitPeriod))
            QuarterRow(R.string.m11_q_pit_reduced_cum, money(q.pitAfterReductionCum))
            QuarterRow(R.string.m11_q_pit_reduced_period, money(q.pitAfterReductionPeriod))
        }
    }
}

@Composable
private fun QuarterRow(@StringRes labelRes: Int, value: String) = TaxLineRow(null, stringResource(labelRes), value)

/** Mục "Theo ngành" của quý đang xem: tên ngành, doanh thu, GTGT, TNCN lũy kế; ngành giảm VAT 20% có hậu tố. */
@Composable
private fun IndustrySection(q: QuarterResult) {
    var open by rememberSaveable { mutableStateOf(false) }
    val dash = stringResource(R.string.m11_placeholder_none)
    Column {
        CollapsibleHeader(stringResource(R.string.m11_decl_industry_title), open, { open = !open })
        if (!open) return
        q.lines.forEach { line ->
            val name = industryNameRes(line.industryCode)?.let { stringResource(it) } ?: line.industryCode
            val suffix = if (line.isVatReduced20) " " + stringResource(R.string.m11_decl_industry_vat_reduced) else ""
            Column(Modifier.padding(vertical = PosSpacing.xs)) {
                Text(name + suffix, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.fillMaxWidth()) {
                    IndustryCell(stringResource(R.string.m11_list_revenue), MoneyInput.format(line.revenueCum), Modifier.weight(1f))
                    IndustryCell(stringResource(R.string.m11_ov_vat), formatTaxMoney(line.vatCum, dash), Modifier.weight(1f))
                    IndustryCell(stringResource(R.string.m11_ov_pit), formatTaxMoney(line.pitCum, dash), Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun IndustryCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        MoneyText(value, MoneyTextStyles.small(), MaterialTheme.colorScheme.onSurface, autoSize = true)
    }
}

/** Thông báo năm: chỉ có doanh thu năm và doanh thu từng quý, không có chỉ tiêu thuế. */
@Composable
fun NoticeRevenueCard(d: TaxDeclaration, modifier: Modifier = Modifier) {
    AppSectionCard(stringResource(R.string.m11_decl_lines_title), Icons.Default.AccountBalance, modifier) {
        TaxLineRow(null, stringResource(R.string.m11_decl_notice_revenue), MoneyInput.format(d.item.revenueTotal), bold = true)
        d.quarters.forEach { q ->
            TaxLineRow(null, stringResource(R.string.m11_decl_quarter_title, q.quarter), MoneyInput.format(q.revenuePeriod))
        }
    }
}

/** Có hiển thị bảng chỉ tiêu theo loại tờ khai. */
@Composable
fun DeclarationLinesSection(d: TaxDeclaration, modifier: Modifier = Modifier) {
    when (d.periodType) {
        TaxPeriodType.ANNUAL_SETTLEMENT -> d.settlement?.let { SettlementLinesCard(d, it, modifier) }
        TaxPeriodType.ANNUAL_NOTICE -> NoticeRevenueCard(d, modifier)
        TaxPeriodType.QUARTER -> QuarterBlocksCard(d, modifier)
    }
}

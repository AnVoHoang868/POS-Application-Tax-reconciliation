package com.pos.tax.reconciliation.ui.feature.tax.declaration.components

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material3.HorizontalDivider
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
import com.pos.tax.reconciliation.ui.feature.tax.components.RowEmphasis
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxKeyValueRow
import com.pos.tax.reconciliation.ui.feature.tax.components.WARNING_EXPENSE_EXCEEDS
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.declaration.industryNameRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Hàng tiêu đề gập được (cao tối thiểu 48dp), có dòng tóm tắt khi đang đóng; trạng thái mở do người gọi nhớ. */
@Composable
private fun CollapsibleHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    summary: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Column(Modifier.fillMaxWidth().heightIn(min = PosSize.touch).clickable(role = Role.Button, onClick = onToggle).padding(vertical = PosSpacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            trailing?.invoke()
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = stringResource(if (expanded) R.string.m11_decl_collapse else R.string.m11_decl_expand)
            )
        }
        if (!expanded && summary != null) {
            Text(summary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Nhãn nhóm trong bảng (Lũy kế, Trong quý, Thuế...). */
@Composable
private fun GroupLabel(@StringRes res: Int) {
    Text(
        stringResource(res),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = PosSpacing.m, bottom = PosSpacing.xs)
    )
}

// ---- Quyết toán ----

/** Chỉ tiêu quyết toán [09] đến [20] (mẫu 02/CNKD-TNCN-QTT) chia ba nhóm; [17] nổi bật. Chỉ tiêu chưa làm ở v1 không hiển thị. */
@Composable
fun SettlementLinesCard(d: TaxDeclaration, s: Settlement, modifier: Modifier = Modifier) {
    val dash = stringResource(R.string.m11_placeholder_none)
    val notEntered = stringResource(R.string.m11_value_not_entered)
    var groupsOpen by rememberSaveable { mutableStateOf(false) }
    val expenseExceeds = d.warnings.any { it.code == WARNING_EXPENSE_EXCEEDS }
    AppSectionCard(stringResource(R.string.m11_decl_lines_title), Icons.Default.ListAlt, modifier, tonal = true) {
        Column {
            GroupLabel(R.string.m11_decl_group_revenue)
            SettlementRow(R.string.m11_line_code_l09, R.string.m11_line_l09, formatTaxMoney(s.l09, dash), RowEmphasis.Strong)
            SettlementRow(R.string.m11_line_code_l10, R.string.m11_line_l10, formatTaxMoney(s.l10, dash), RowEmphasis.Strong)
            val groups = EXPENSE_GROUPS.filter { (s.l10Groups[it.key] ?: 0L) > 0L }
            if (groups.isNotEmpty()) {
                CollapsibleHeader(stringResource(R.string.m11_decl_groups_title), groupsOpen, { groupsOpen = !groupsOpen })
                if (groupsOpen) groups.forEach { g -> SettlementRow(g.codeRes, g.labelRes, formatTaxMoney(s.l10Groups[g.key], dash)) }
            }
            GroupLabel(R.string.m11_decl_group_taxable)
            SettlementRow(R.string.m11_line_code_l11, R.string.m11_line_l11, formatTaxMoney(s.l11, dash))
            SettlementRow(R.string.m11_line_code_l12, R.string.m11_line_l12, s.l12.toPercentText())
            SettlementRow(
                R.string.m11_line_code_l13, R.string.m11_line_l13, formatTaxMoney(s.l13, dash),
                noteRes = if (expenseExceeds) R.string.m11_line_l13_zero_note else null
            )
            SettlementRow(R.string.m11_line_code_l13a, R.string.m11_line_l13a, formatTaxMoney(s.l13a, dash), noteRes = R.string.m11_line_l13a_note)
            SettlementRow(R.string.m11_line_code_l14, R.string.m11_line_l14, formatTaxMoney(s.l14, dash))
            GroupLabel(R.string.m11_decl_group_tax)
            SettlementRow(R.string.m11_line_code_l15, R.string.m11_line_l15, formatTaxMoney(s.l15, notEntered))
            SettlementRow(R.string.m11_line_code_l16, R.string.m11_line_l16, formatTaxMoney(s.l16, dash))
            SettlementRow(R.string.m11_line_code_l17, R.string.m11_line_l17, formatTaxMoney(s.l17, dash), RowEmphasis.Total)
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
    emphasis: RowEmphasis = RowEmphasis.Normal,
    @StringRes noteRes: Int? = null
) {
    TaxKeyValueRow(
        label = stringResource(labelRes),
        value = value,
        code = stringResource(codeRes),
        emphasis = emphasis,
        note = noteRes?.let { stringResource(it) }
    )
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

// ---- Tờ khai quý ----

/** Tờ khai quý: mỗi quý một khối gập (quý của tờ khai mở sẵn; đóng thì có dòng tóm tắt), kèm mục "Theo ngành". */
@Composable
fun QuarterBlocksCard(d: TaxDeclaration, modifier: Modifier = Modifier) {
    AppSectionCard(stringResource(R.string.m11_decl_lines_title), Icons.Default.ListAlt, modifier, tonal = true) {
        Column {
            d.quarters.forEachIndexed { index, q ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                QuarterBlock(d, q)
            }
            d.currentQuarter?.takeIf { it.lines.isNotEmpty() }?.let {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                IndustrySection(it)
            }
        }
    }
}

@Composable
private fun QuarterBlock(d: TaxDeclaration, q: QuarterResult) {
    var open by rememberSaveable(q.quarter) { mutableStateOf(q.quarter == d.throughQuarter) }
    val dash = stringResource(R.string.m11_placeholder_none)
    fun money(v: Long?) = formatTaxMoney(v, dash)
    val summary = when {
        !q.computed -> stringResource(R.string.m11_ov_not_computed_short)
        q.pitCum != null -> stringResource(R.string.m11_decl_q_summary_pit, money(q.revenueCum), money(q.vatCum), money(q.pitCum))
        else -> stringResource(R.string.m11_decl_q_summary, money(q.revenueCum), money(q.vatCum))
    }
    Column {
        CollapsibleHeader(
            title = stringResource(R.string.m11_decl_quarter_title, q.quarter),
            expanded = open,
            onToggle = { open = !open },
            summary = summary,
            trailing = if (q.partial) { { AppStatusChip(stringResource(R.string.m11_ov_partial), ChipTone.Warning, accessible = true) } } else null
        )
        if (!open) return
        if (!q.computed) {
            Text(
                stringResource(R.string.m11_decl_quarter_not_computed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = PosSpacing.s)
            )
            return
        }
        val profit = d.pitMethod == PitMethod.PROFIT_BASED
        GroupLabel(R.string.m11_decl_group_cumulative)
        QuarterRow(R.string.m11_list_revenue, money(q.revenueCum))
        QuarterRow(R.string.m11_ov_vat, money(q.vatCum))
        if (profit) {
            QuarterRow(R.string.m11_q_prov_short, money(q.provisionalCum))
            QuarterRow(R.string.m11_q_prov_reduced_short, money(q.provisionalAfterReductionCum))
        } else {
            QuarterRow(R.string.m11_ov_pit, money(q.pitCum))
            QuarterRow(R.string.m11_q_pit_reduced_short, money(q.pitAfterReductionCum))
        }
        GroupLabel(R.string.m11_decl_group_period)
        QuarterRow(R.string.m11_list_revenue, money(q.revenuePeriod))
        QuarterRow(R.string.m11_ov_vat, money(q.vatPeriod))
        if (profit) {
            QuarterRow(R.string.m11_q_prov_short, money(q.provisionalPeriod))
            QuarterRow(R.string.m11_q_prov_reduced_short, money(q.provisionalAfterReductionPeriod))
        } else {
            QuarterRow(R.string.m11_ov_pit, money(q.pitPeriod))
            QuarterRow(R.string.m11_q_pit_reduced_short, money(q.pitAfterReductionPeriod))
        }
    }
}

@Composable
private fun QuarterRow(@StringRes labelRes: Int, value: String) = TaxKeyValueRow(stringResource(labelRes), value)

/** Mục "Theo ngành" của quý đang xem: mỗi ngành một nhóm ba hàng (doanh thu, GTGT, TNCN lũy kế); ngành giảm VAT 20% có hậu tố. */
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
            Text(name + suffix, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = PosSpacing.s))
            TaxKeyValueRow(stringResource(R.string.m11_list_revenue), MoneyInput.format(line.revenueCum))
            TaxKeyValueRow(stringResource(R.string.m11_ov_vat), formatTaxMoney(line.vatCum, dash))
            TaxKeyValueRow(stringResource(R.string.m11_ov_pit), formatTaxMoney(line.pitCum, dash))
        }
    }
}

// ---- Thông báo năm ----

/** Thông báo năm: chỉ có doanh thu năm và doanh thu từng quý, không có chỉ tiêu thuế. */
@Composable
fun NoticeRevenueCard(d: TaxDeclaration, modifier: Modifier = Modifier) {
    AppSectionCard(stringResource(R.string.m11_decl_lines_title), Icons.Default.AccountBalance, modifier, tonal = true) {
        Column {
            TaxKeyValueRow(stringResource(R.string.m11_decl_notice_revenue), MoneyInput.format(d.item.revenueTotal), emphasis = RowEmphasis.Strong)
            d.quarters.forEach { q ->
                TaxKeyValueRow(stringResource(R.string.m11_decl_quarter_title, q.quarter), MoneyInput.format(q.revenuePeriod))
            }
        }
    }
}

/** Bảng chỉ tiêu theo loại tờ khai. */
@Composable
fun DeclarationLinesSection(d: TaxDeclaration, modifier: Modifier = Modifier) {
    when (d.periodType) {
        TaxPeriodType.ANNUAL_SETTLEMENT -> d.settlement?.let { SettlementLinesCard(d, it, modifier) }
        TaxPeriodType.ANNUAL_NOTICE -> NoticeRevenueCard(d, modifier)
        TaxPeriodType.QUARTER -> QuarterBlocksCard(d, modifier)
    }
}

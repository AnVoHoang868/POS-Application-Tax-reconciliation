package com.pos.tax.reconciliation.ui.feature.more.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.CashflowActionButton
import com.pos.tax.reconciliation.ui.common.Emphasis
import com.pos.tax.reconciliation.ui.theme.CashflowKind

/**
 * Nhóm "Thu chi & Sổ quỹ" trong menu Thêm: hai nút nhanh [Chi tiền] [Thu tiền] (tonal, màu cố định theo loại ở sáng và
 * tối, cùng độ nổi; font lớn thì xếp dọc) rồi các hàng danh sách. Mọi mục đạt trong 2 lần chạm từ màn chính.
 * Hàng nào không có quyền thì không truyền vào [entries].
 */
@Composable
internal fun CashbookMenuSection(
    onExpense: () -> Unit,
    onIncome: () -> Unit,
    entries: List<MenuEntry>,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        Text(
            text = stringResource(R.string.m9_more_section).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
        )
        AppSurfaceCard {
            QuickActions(onExpense, onIncome)
            entries.forEach { entry ->
                HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant)
                MenuRow(entry)
            }
        }
    }
}

@Composable
private fun QuickActions(onExpense: () -> Unit, onIncome: () -> Unit) {
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val expense: @Composable (Modifier) -> Unit = { m ->
        CashflowActionButton(CashflowKind.Expense, stringResource(R.string.m9_more_quick_expense), onExpense, m, emphasis = Emphasis.Tonal, height = 52.dp)
    }
    val income: @Composable (Modifier) -> Unit = { m ->
        CashflowActionButton(CashflowKind.Income, stringResource(R.string.m9_more_quick_income), onIncome, m, emphasis = Emphasis.Tonal, height = 52.dp)
    }
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            expense(Modifier.fillMaxWidth())
            income(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            expense(Modifier.weight(1f))
            income(Modifier.weight(1f))
        }
    }
}

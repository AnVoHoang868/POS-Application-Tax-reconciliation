package com.pos.tax.reconciliation.ui.feature.supplier_debts.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.OnBrandMuted
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/**
 * Phần tổng quan nằm trong đầu trang thương hiệu: tổng còn nợ, số khoản / nhà cung cấp, và một dòng báo
 * khoản quá hạn (hoặc báo không có). Chỉ là phần trình bày.
 */
@Composable
internal fun DebtHeroSummary(summary: DebtSummary, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = stringResource(R.string.m7_summary_total),
            style = MaterialTheme.typography.labelLarge,
            color = OnBrandMuted
        )
        Text(
            text = CurrencyFormatter.formatVnd(summary.totalRemain),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.ExtraBold,
            color = AppWhite
        )
        Text(
            text = stringResource(R.string.m7_summary_open_count, summary.openDebtCount, summary.supplierCount),
            style = MaterialTheme.typography.bodyMedium,
            color = OnBrandMuted
        )
        Spacer(Modifier.height(12.dp))
        OverdueStrip(summary)
    }
}

/** Dải mờ cuối đầu trang: có khoản quá hạn thì nêu số khoản và số tiền, không thì báo yên tâm. */
@Composable
private fun OverdueStrip(summary: DebtSummary) {
    val hasOverdue = summary.overdueRemain > 0L
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppWhite.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(
            imageVector = if (hasOverdue) Icons.Default.Warning else Icons.Default.CheckCircle,
            contentDescription = null,
            tint = if (hasOverdue) SemanticWarning else AppWhite,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = if (hasOverdue) stringResource(R.string.m7_summary_overdue_chip, summary.overdueDebtCount)
            else stringResource(R.string.m7_summary_no_overdue),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = AppWhite,
            modifier = Modifier.weight(1f)
        )
        if (hasOverdue) {
            Text(
                text = CurrencyFormatter.formatVnd(summary.overdueRemain),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = AppWhite
            )
        }
    }
}

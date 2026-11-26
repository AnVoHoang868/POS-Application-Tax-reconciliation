package com.pos.tax.reconciliation.ui.feature.reports.components.charts

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R

/** Axis-sized money text such as "1,2 tr"; the unit words come from resources. */
@Composable
fun compactMoneyText(value: Long): String {
    val amount = compactAmount(value)
    return when (amount.unit) {
        CompactUnit.None -> amount.number
        CompactUnit.Thousand -> stringResource(R.string.rep_unit_thousand, amount.number)
        CompactUnit.Million -> stringResource(R.string.rep_unit_million, amount.number)
        CompactUnit.Billion -> stringResource(R.string.rep_unit_billion, amount.number)
    }
}

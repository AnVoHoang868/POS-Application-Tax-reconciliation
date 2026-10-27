package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment

/**
 * Thân màn chi tiết: thông tin phiếu, các dòng đếm (LazyColumn có key), tổng thừa/thiếu cho người duyệt
 * hoặc ghi chú đếm mù cho người không duyệt.
 */
@Composable
internal fun StockCountDetailBody(
    adjustment: StockAdjustment,
    showDiff: Boolean,
    hasDiffData: Boolean,
    totalSurplus: java.math.BigDecimal,
    totalDeficit: java.math.BigDecimal,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") { StockCountSummaryHeader(adjustment, Modifier.entrance()) }
        if (showDiff && hasDiffData) {
            item(key = "totals") { StockCountTotalsRow(surplus = totalSurplus, deficit = totalDeficit) }
        }
        item(key = "info") { StockCountInfoCard(adjustment) }
        item(key = "lines_title") {
            Text(
                text = stringResource(R.string.stockcount_detail_lines_title, adjustment.lines.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        if (!showDiff) item(key = "blind_note") { StockCountBlindNote() }
        items(adjustment.lines, key = { "${it.lineNo}:${it.id}" }) { line ->
            StockCountLineRow(line = line, showDiff = showDiff)
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.cashbook.report.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookReport
import com.pos.tax.reconciliation.domain.model.cashbook.ReportLine
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.TxnTone
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.account.components.txnPresentation
import com.pos.tax.reconciliation.ui.feature.account.components.txnStyle
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.RetryButton
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.cashbook.components.VnDateField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatBalance
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedLedger
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.cashbook.report.*

internal const val LOAD_MORE_THRESHOLD = 4

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ReportBody(
    uiState: CashbookReportUiState,
    listState: LazyListState,
    onEvent: (CashbookReportUiEvent) -> Unit,
    onOpenExpense: (String) -> Unit
) {
    LoadMoreOnNearEnd(listState, hasMore = uiState.nextCursor != null) { onEvent(CashbookReportUiEvent.OnLoadMore) }
    val days = remember(uiState.lines) { groupLinesByDay(uiState.lines) }
    val side = Modifier.padding(horizontal = 16.dp)
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "filters") { ReportFilters(uiState, onEvent) }
        val report = uiState.report
        if (uiState.isLoading || report == null) {
            item(key = "skeleton_cards") { SkeletonRows(2, side, tag = "m9_skeleton_cards") }
            item(key = "skeleton_rows") { SkeletonRows(6, side) }
            return@LazyColumn
        }
        item(key = "cards") { ReportCards(report, side) }
        item(key = "split") { ReportSplitCard(report, side) }
        item(key = "notes") { ReportNotes(uiState, side) }
        if (report.breakdown.isNotEmpty()) {
            item(key = "breakdown") { BreakdownSection(report, uiState.breakdownExpanded, onEvent, side) }
        }
        item(key = "lines_title") {
            Text(
                stringResource(R.string.m9_rpt_lines_title, (uiState.total ?: uiState.lines.size.toLong()).toInt()),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = side
            )
        }
        if (uiState.lines.isEmpty()) {
            item(key = "empty") { EmptyPeriod(onEvent) }
            return@LazyColumn
        }
        days.forEach { day ->
            stickyHeader(key = "h_${day.key}") { DayHeader(day.date?.toDisplay().orEmpty()) }
            item(key = day.key) {
                DayCard(day, uiState.showBalanceAfter, uiState.accountId == null, side, onOpenExpense)
            }
        }
        item(key = "footer") { ReportFooter(uiState, onEvent) }
    }
}

/** Tiêu đề ngày dính đỉnh: nền gần đặc để dòng cuộn qua không lẫn vào chữ. */
@Composable
private fun DayHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .heightIn(min = 40.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    )
}

internal sealed interface ReportRow {
    val key: String

    data class Day(val date: VnDate?, val seq: Int) : ReportRow {
        override val key: String get() = "d_$seq"
    }

    data class Line(val line: ReportLine) : ReportRow {
        override val key: String get() = line.id
    }
}

/** Danh sách tăng dần theo thời gian (đúng thứ tự máy chủ), nhóm theo ngày giờ Việt Nam. */
internal fun groupByDay(lines: List<ReportLine>): List<ReportRow> {
    val out = ArrayList<ReportRow>(lines.size + 8)
    var last: VnDate? = null
    var first = true
    lines.forEach { l ->
        val day = VnTime.dateOf(l.occurredAt)
        if (first || day != last) {
            out += ReportRow.Day(day, out.size)
            last = day
            first = false
        }
        out += ReportRow.Line(l)
    }
    return out
}


/** Gần cuối danh sách (còn <= [LOAD_MORE_THRESHOLD] dòng) và còn trang sau thì tải tiếp. */
@Composable
internal fun LoadMoreOnNearEnd(listState: LazyListState, hasMore: Boolean, onLoadMore: () -> Unit) {
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, hasMore) { if (nearEnd && hasMore) onLoadMore() }
}

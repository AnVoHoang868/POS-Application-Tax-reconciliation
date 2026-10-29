package com.pos.tax.reconciliation.ui.feature.cashbook.list.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.ArtErrorState
import com.pos.tax.reconciliation.ui.common.CashflowActionButton
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.Emphasis
import com.pos.tax.reconciliation.ui.common.ErrorKind
import com.pos.tax.reconciliation.ui.common.ShimmerBlock
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.fadingEdges
import com.pos.tax.reconciliation.ui.common.shimmer
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ExpenseListUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ExpenseListUiState
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ListFilter
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ListPeriod
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ListRow
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ListSheet
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.cashflowTone
import com.pos.tax.reconciliation.ui.theme.successContent

/** Rỗng chưa lọc: minh họa lớn, câu hướng dẫn, hai nút Chi/Thu (tonal) và "Quản lý danh mục". */
@Composable
internal fun EmptyUnfiltered(
    uiState: ExpenseListUiState,
    onCreateExpense: (ExpenseType) -> Unit,
    onOpenCategories: () -> Unit
) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Receipt) },
        title = stringResource(R.string.m9_list_empty_title),
        message = stringResource(R.string.m9_list_empty_message),
        primary = {
            val stacked = LocalDensity.current.fontScale >= 1.3f
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    EmptyActions(uiState, onCreateExpense, Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    EmptyActions(uiState, onCreateExpense, Modifier.weight(1f))
                }
            }
        },
        secondary = {
            TextButton(onClick = onOpenCategories, modifier = Modifier.heightIn(min = 48.dp).padding(top = 8.dp)) {
                Text(stringResource(R.string.m9_list_empty_manage_categories))
            }
        }
    )
}

@Composable
private fun EmptyActions(uiState: ExpenseListUiState, onCreateExpense: (ExpenseType) -> Unit, modifier: Modifier) {
    CashflowActionButton(
        CashflowKind.Expense, stringResource(R.string.m9_list_btn_expense), { onCreateExpense(ExpenseType.EXPENSE) },
        modifier, enabled = uiState.writeEnabled, emphasis = Emphasis.Tonal
    )
    CashflowActionButton(
        CashflowKind.Income, stringResource(R.string.m9_list_btn_income), { onCreateExpense(ExpenseType.OTHER_INCOME) },
        modifier, enabled = uiState.writeEnabled, emphasis = Emphasis.Tonal
    )
}

/** Bộ lọc: phân đoạn Tất cả / Chi / Thu khác (biểu tượng, màu theo loại, chỉ báo trượt) và hàng chip có mép mờ. */
@Composable
internal fun ExpenseFilters(uiState: ExpenseListUiState, onEvent: (ExpenseListUiEvent) -> Unit) {
    val filter = uiState.filter
    val enabled = !uiState.isLoading
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppSegmentedControl(
            options = listOf<Pair<ExpenseType?, String>>(
                null to stringResource(R.string.m9_list_filter_all),
                ExpenseType.EXPENSE to stringResource(R.string.m9_type_expense),
                ExpenseType.OTHER_INCOME to stringResource(R.string.m9_type_income)
            ),
            selected = filter.type,
            onSelect = { onEvent(ExpenseListUiEvent.OnTypeSelected(it)) },
            enabled = enabled,
            leadingIcons = listOf(null, Icons.Default.ArrowUpward, Icons.Default.ArrowDownward),
            selectedContentColors = listOf(null, cashflowTone(CashflowKind.Expense).accent, successContent()),
            animatedIndicator = true
        )
        val scroll = rememberScrollState()
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().fadingEdges(scroll).horizontalScroll(scroll)
        ) {
            PillChip(
                label = periodLabel(filter),
                selected = filter.period != ListPeriod.THIS_MONTH,
                onClick = { if (enabled) onEvent(ExpenseListUiEvent.OnOpenSheet(ListSheet.PERIOD)) },
                trailingIcon = Icons.Default.ArrowDropDown
            )
            PillChip(
                label = filter.categoryId?.let { id -> uiState.categories.firstOrNull { it.id == id }?.name }
                    ?: stringResource(R.string.m9_list_filter_category),
                selected = filter.categoryId != null,
                onClick = { if (enabled) onEvent(ExpenseListUiEvent.OnOpenSheet(ListSheet.CATEGORY)) },
                trailingIcon = Icons.Default.ArrowDropDown
            )
            PillChip(
                label = filter.accountId?.let { id -> uiState.accountOptions.firstOrNull { it.id == id }?.name }
                    ?: stringResource(R.string.m9_list_filter_account),
                selected = filter.accountId != null,
                onClick = { if (enabled) onEvent(ExpenseListUiEvent.OnOpenSheet(ListSheet.ACCOUNT)) },
                trailingIcon = Icons.Default.ArrowDropDown
            )
            if (uiState.hasActiveFilters) {
                TextButton(
                    onClick = { onEvent(ExpenseListUiEvent.OnClearFilters) },
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.m9_list_filter_clear)) }
            }
        }
    }
}

@Composable
internal fun periodLabel(filter: ListFilter): String = when (filter.period) {
    ListPeriod.TODAY -> stringResource(R.string.m9_list_period_today)
    ListPeriod.LAST_7_DAYS -> stringResource(R.string.m9_list_period_7d)
    ListPeriod.THIS_MONTH -> stringResource(R.string.m9_list_period_this_month)
    ListPeriod.LAST_MONTH -> stringResource(R.string.m9_list_period_last_month)
    ListPeriod.ALL -> stringResource(R.string.m9_list_period_all)
    ListPeriod.CUSTOM -> listOfNotNull(filter.customFrom?.toDisplay(), filter.customTo?.toDisplay()).joinToString(" – ")
        .ifBlank { stringResource(R.string.m9_list_filter_period) }
}

/** Rỗng khi đã lọc: biểu tượng FilterAltOff, câu gợi ý và nút "Xóa bộ lọc" 48dp. */
@Composable
internal fun EmptyFiltered(onEvent: (ExpenseListUiEvent) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(24.dp)
    ) {
        Icon(Icons.Default.FilterAltOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(64.dp))
        Text(
            stringResource(R.string.m9_list_empty_filter_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp)
        )
        Text(
            stringResource(R.string.m9_list_empty_filtered_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
        OutlinedButton(onClick = { onEvent(ExpenseListUiEvent.OnClearFilters) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.m9_list_filter_clear))
        }
    }
}

/** Tiêu đề ngày dính đỉnh: ngày bên trái, tổng ngày "Chi … · Thu …" bên phải (chỉ khi nhóm đủ dữ liệu). */
@Composable
internal fun StickyDayHeader(row: ListRow.Day, today: VnDate, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val date = row.date
    val text = when (date) {
        null -> ""
        today -> stringResource(R.string.m9_day_today)
        today.plusDays(-1) -> stringResource(R.string.m9_day_yesterday)
        else -> date.toDisplay()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.background)
            .heightIn(min = 40.dp)
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        row.totals?.let { t ->
            val chi = MoneyInput.format(t.expense).removeSuffix(" đ")
            val thu = MoneyInput.format(t.income).removeSuffix(" đ")
            val desc = stringResource(R.string.m9_list_day_total_desc, chi, thu)
            Text(
                stringResource(R.string.m9_list_day_total, chi, thu),
                style = MoneyTextStyles.small(),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = desc }
            )
        }
    }
}

@Composable
internal fun ListFooter(uiState: ExpenseListUiState, onEvent: (ExpenseListUiEvent) -> Unit) {
    when {
        uiState.isLoadingMore -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        uiState.loadMoreError -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            Text(stringResource(R.string.m9_load_more_error), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { onEvent(ExpenseListUiEvent.OnRetryLoadMore) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.m9_retry))
            }
        }
        uiState.nextCursor == null && uiState.total != null -> Text(
            stringResource(R.string.m9_list_footer_count, uiState.items.size, uiState.total.toInt()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(8.dp)
        )
    }
}

/** Khung xương đúng khuôn: thẻ tổng, tiêu đề ngày, năm hàng (tile 40dp, hai thanh chữ, thanh số) trong một thẻ nhóm. */
@Composable
internal fun ListSkeleton(modifier: Modifier = Modifier) {
    SkeletonScope {
        Column(modifier.testTag("m9_skeleton"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ShimmerBlock(
                Modifier.fillMaxWidth().height(132.dp).testTag("m9_skeleton_summary"),
                RoundedCornerShape(20.dp)
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                ShimmerBlock(Modifier.width(80.dp).height(14.dp))
                ShimmerBlock(Modifier.width(120.dp).height(14.dp))
            }
            AppSurfaceCard {
                repeat(5) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShimmerBlock(Modifier.size(40.dp), RoundedCornerShape(12.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShimmerBlock(Modifier.fillMaxWidth(0.55f).height(14.dp))
                            ShimmerBlock(Modifier.fillMaxWidth(0.8f).height(12.dp))
                        }
                        ShimmerBlock(Modifier.width(72.dp).height(16.dp))
                    }
                }
            }
        }
    }
}

/** Lỗi trang đầu: phân loại mất mạng / còn lại, giữ bộ lọc ở trên (do màn quyết định). */
@Composable
internal fun ListErrorState(loadErrorRes: Int, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val network = loadErrorRes == R.string.m9_err_network
    ArtErrorState(
        kind = if (network) ErrorKind.Network else ErrorKind.Server,
        title = stringResource(if (network) R.string.m9_state_error_offline_title else R.string.m9_state_error_title),
        message = stringResource(loadErrorRes),
        retryLabel = stringResource(R.string.m9_retry),
        onRetry = onRetry,
        modifier = modifier
    )
}

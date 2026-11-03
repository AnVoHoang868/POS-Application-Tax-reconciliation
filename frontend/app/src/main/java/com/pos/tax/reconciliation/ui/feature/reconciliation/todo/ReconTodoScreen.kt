package com.pos.tax.reconciliation.ui.feature.reconciliation.todo

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconListItem
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.LoadMoreOnNearEnd
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodChipsRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodRangeSheet
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFormat
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconLabels
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPrimaryAction
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconResultChip
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.NoPermissionContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PlanUnsupportedContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconBanners
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction

/** M10-S3 danh sách "Cần xử lý" và "Đã xử lý". */
@Composable
fun ReconTodoScreen(
    onNavigateBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenImport: () -> Unit,
    viewModel: ReconTodoViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(online) { viewModel.onEvent(ReconTodoUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(ReconTodoUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ReconTodoUiEffect.NavigateToDetail -> onOpenDetail(effect.id)
                ReconTodoUiEffect.NavigateToImport -> onOpenImport()
                ReconTodoUiEffect.Close -> onNavigateBack()
                is ReconTodoUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
            }
        }
    }
    ReconTodoContent(state, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun ReconTodoContent(
    state: ReconTodoUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (ReconTodoUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.recon_todo_title),
                    subtitle = subtitleText(state),
                    onBack = onNavigateBack,
                    bottomPadding = 16.dp
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ReconBanners(isReadOnly = state.isReadOnly, isOnline = state.isOnline)
            when {
                state.planUnsupported -> PlanUnsupportedContent(onBack = onNavigateBack)
                !state.permissionsLoaded -> LoadingState()
                !state.canUse -> NoPermissionContent(onBack = onNavigateBack)
                else -> {
                    Filters(state, onEvent)
                    TodoBody(state, onEvent, Modifier.weight(1f))
                }
            }
        }
    }
    state.periodDraft?.let { draft ->
        PeriodRangeSheet(
            draft = draft,
            today = state.today,
            onFromPicked = { onEvent(ReconTodoUiEvent.OnDraftFromPicked(it)) },
            onToPicked = { onEvent(ReconTodoUiEvent.OnDraftToPicked(it)) },
            onApply = { onEvent(ReconTodoUiEvent.OnApplyPeriod) },
            onDismiss = { onEvent(ReconTodoUiEvent.OnDismissPeriodSheet) }
        )
    }
}

@Composable
private fun subtitleText(state: ReconTodoUiState): String? = when {
    state.loading || state.loadError != null || state.items.isEmpty() -> null
    state.hasMore -> stringResource(R.string.recon_todo_subtitle_more, state.items.size)
    else -> stringResource(R.string.recon_todo_subtitle, state.items.size)
}

/** Chip kết quả, phân đoạn trạng thái xử lý, chip kỳ. Khóa khi đang tải trang đầu. */
@Composable
private fun Filters(state: ReconTodoUiState, onEvent: (ReconTodoUiEvent) -> Unit) {
    val enabled = !state.loading
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        ) {
            val chips = buildList {
                add(ResultFilter.ALL to R.string.recon_todo_filter_all)
                add(ResultFilter.UNMATCHED to R.string.recon_todo_filter_unmatched)
                add(ResultFilter.UNDERPAID to R.string.recon_todo_filter_underpaid)
                add(ResultFilter.OVERPAID to R.string.recon_todo_filter_overpaid)
                if (state.filter.result == ResultFilter.DIFF) add(ResultFilter.DIFF to R.string.recon_todo_filter_diff)
            }
            chips.forEach { (filter, label) ->
                PillChip(
                    label = stringResource(label),
                    selected = state.filter.result == filter,
                    onClick = { if (enabled) onEvent(ReconTodoUiEvent.OnResultFilterSelected(filter)) },
                    height = 40.dp
                )
            }
        }
        AppSegmentedControl(
            options = listOf(
                TodoTab.PENDING to stringResource(R.string.recon_todo_seg_pending),
                TodoTab.HANDLED to stringResource(R.string.recon_todo_seg_resolved)
            ),
            selected = state.filter.tab,
            onSelect = { onEvent(ReconTodoUiEvent.OnTabSelected(it)) },
            enabled = enabled,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            PeriodChipsRow(
                filter = state.filter.period,
                onSelect = { onEvent(ReconTodoUiEvent.OnPeriodSelected(it)) },
                enabled = enabled,
                modifier = Modifier.weight(1f)
            )
            if (!state.filter.isDefault) {
                TextButton(
                    onClick = { onEvent(ReconTodoUiEvent.OnClearFilters) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.recon_common_clear_filter)) }
            }
        }
    }
}

@Composable
private fun TodoBody(state: ReconTodoUiState, onEvent: (ReconTodoUiEvent) -> Unit, modifier: Modifier) {
    Box(modifier.fillMaxWidth()) {
        when {
            state.loading -> SkeletonRows(count = 6, modifier = Modifier.padding(16.dp), tag = "recon_skeleton")
            state.loadError != null -> TodoMessage(
                icon = Icons.Default.ErrorOutline,
                title = stringResource(
                    if (state.loadError == ReconIssue.NETWORK) R.string.recon_err_network else R.string.recon_common_load_error
                ),
                message = null,
                actionLabel = stringResource(R.string.recon_common_retry),
                actionEnabled = true,
                onAction = { onEvent(ReconTodoUiEvent.OnRetry) }
            )
            state.isEmptyPendingUnfiltered -> TodoMessage(
                icon = Icons.Default.CheckCircle,
                title = stringResource(R.string.recon_todo_empty_title),
                message = stringResource(R.string.recon_todo_empty_message),
                actionLabel = stringResource(R.string.recon_hub_btn_import),
                actionEnabled = state.importEnabled,
                onAction = { onEvent(ReconTodoUiEvent.OnImportClicked) }
            )
            state.isEmptyHandledUnfiltered -> TodoMessage(
                icon = Icons.Default.CheckCircle,
                title = stringResource(R.string.recon_todo_empty_resolved),
                message = null,
                actionLabel = null,
                actionEnabled = false,
                onAction = {}
            )
            state.isEmptyFiltered -> TodoMessage(
                icon = Icons.Default.Search,
                title = stringResource(R.string.recon_todo_empty_filter),
                message = null,
                actionLabel = stringResource(R.string.recon_common_clear_filter),
                actionEnabled = true,
                onAction = { onEvent(ReconTodoUiEvent.OnClearFilters) }
            )
            else -> TodoList(state, onEvent)
        }
    }
}

/** Trạng thái rỗng và lỗi: biểu tượng, câu hướng dẫn bước tiếp, nút hành động (không bắt buộc). */
@Composable
private fun TodoMessage(
    icon: ImageVector,
    title: String,
    message: String?,
    actionLabel: String?,
    actionEnabled: Boolean,
    onAction: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(32.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        if (message != null) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (actionLabel != null) ReconPrimaryAction(actionLabel, onAction, enabled = actionEnabled)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodoList(state: ReconTodoUiState, onEvent: (ReconTodoUiEvent) -> Unit) {
    val listState = rememberLazyListState()
    val rows = remember(state.items) { TodoGrouping.rows(state.items) }
    LoadMoreOnNearEnd(listState = listState, hasMore = state.hasMore && !state.loadMoreError, key = state.nextCursor) {
        onEvent(ReconTodoUiEvent.OnLoadMore)
    }
    LazyColumn(
        state = listState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().testTag("recon_todo_list")
    ) {
        itemsIndexed(rows, key = { index, row ->
            when (row) {
                is TodoRow.Header -> "h-$index"
                is TodoRow.Item -> row.item.id
            }
        }) { _, row ->
            when (row) {
                is TodoRow.Header -> DayHeader(row, state.today)
                is TodoRow.Item -> TodoCard(row.item, state.filter.tab, onClick = { onEvent(ReconTodoUiEvent.OnItemClicked(row.item.id)) })
            }
        }
        item(key = "footer") {
            when {
                state.loadingMore -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                state.loadMoreError -> ReconOutlinedAction(
                    text = stringResource(R.string.recon_common_load_more_error),
                    onClick = { onEvent(ReconTodoUiEvent.OnRetryLoadMore) },
                    modifier = Modifier.fillMaxWidth()
                )
                !state.hasMore -> Text(
                    text = stringResource(R.string.recon_todo_footer_end, state.items.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun DayHeader(row: TodoRow.Header, today: com.pos.tax.reconciliation.core.util.VnDate) {
    val text = when (TodoGrouping.label(row.date, today)) {
        DayLabel.TODAY -> stringResource(R.string.recon_todo_day_today)
        DayLabel.YESTERDAY -> stringResource(R.string.recon_todo_day_yesterday)
        DayLabel.DATE -> row.date?.toDisplay().orEmpty()
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}

/**
 * Thẻ giao dịch (cao >= 80dp, chạm cả thẻ). Tên đối tác hiển thị; số tài khoản đối tác chỉ ở dạng che do máy chủ trả. Nội dung
 * chuyển khoản chỉ 1 dòng (đầy đủ ở màn chi tiết). Không ghi nội dung vào log.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodoCard(item: ReconListItem, tab: TodoTab, onClick: () -> Unit) {
    AppSurfaceCard(onClick = onClick) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.txn.counterpartyName ?: stringResource(R.string.recon_common_counterparty_unknown),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = ReconFormat.signedMoney(item.txn.amount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            item.txn.description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StatusChips(item, tab)
                Text(
                    text = ReconFormat.time(item.txn.transactionTimeIso),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = item.txn.accountName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                item.txn.counterpartyAccountMasked?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (item.isUnderOrOver) {
                val diffLabel = stringResource(
                    if (item.result == ReconResult.UNDERPAID) R.string.recon_todo_diff_under else R.string.recon_todo_diff_over
                )
                Text(
                    text = stringResource(
                        R.string.recon_todo_expected_actual,
                        ReconFormat.money(item.expectedAmount),
                        ReconFormat.money(item.actualAmount),
                        diffLabel,
                        ReconFormat.money(kotlin.math.abs(item.differenceAmount))
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** Chip kết quả (luôn kèm chữ), nhãn lý do cần chú ý, và với thẻ đã xử lý: "ĐÃ XỬ LÝ" cùng tên hành động. */
@Composable
private fun StatusChips(item: ReconListItem, tab: TodoTab) {
    val handled = item.status != ProcessingStatus.UNHANDLED
    if (handled && tab == TodoTab.HANDLED) {
        AppStatusChip(text = stringResource(R.string.recon_status_resolved), tone = ChipTone.Success)
        val action = item.resolutionAction ?: if (item.status == ProcessingStatus.IGNORED) {
            com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction.IGNORE
        } else null
        if (action != null) {
            Text(
                text = stringResource(ReconLabels.actionRes(action)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        } else {
            ReconResultChip(item.result)
        }
    } else {
        ReconResultChip(item.result)
    }
    ReconLabels.reasonBadgeRes(item.discrepancyReason)?.let {
        AppStatusChip(text = stringResource(it), tone = ChipTone.Neutral)
    }
}

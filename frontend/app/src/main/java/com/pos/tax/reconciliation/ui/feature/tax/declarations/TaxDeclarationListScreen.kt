package com.pos.tax.reconciliation.ui.feature.tax.declarations

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppBottomSheet
import com.pos.tax.reconciliation.ui.common.SheetOptionRow
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.LoadMoreOnNearEnd
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxYearChips
import com.pos.tax.reconciliation.ui.feature.tax.declarations.components.DeclarationCard
import com.pos.tax.reconciliation.ui.feature.tax.declarations.components.DeclarationSkeleton
import com.pos.tax.reconciliation.ui.feature.tax.declarations.components.NewDeclarationSheet
import com.pos.tax.reconciliation.ui.feature.tax.declarations.components.NewDeclarationSheetEnv
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M11-S3: danh sách tờ khai và S3b bảng "Lập tờ khai". */
@Composable
fun TaxDeclarationListScreen(
    onNavigateBack: () -> Unit,
    onOpenDeclaration: (String, DeclarationNotice?) -> Unit,
    onOpenPreview: (year: Int, type: TaxPeriodType, periodNo: Int) -> Unit,
    onOpenProfile: (Int) -> Unit,
    viewModel: TaxDeclarationListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxDeclarationListUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(TaxDeclarationListUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxDeclarationListUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is TaxDeclarationListUiEffect.NavigateToDeclaration -> onOpenDeclaration(effect.declarationId, effect.notice)
                is TaxDeclarationListUiEffect.NavigateToPreview -> onOpenPreview(effect.year, effect.type, effect.periodNo)
                is TaxDeclarationListUiEffect.NavigateToProfile -> onOpenProfile(effect.year)
            }
        }
    }

    TaxDeclarationListContent(uiState, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun TaxDeclarationListContent(
    uiState: TaxDeclarationListUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxDeclarationListUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m11_list_title),
                    subtitle = if (uiState.noPermission) null else stringResource(R.string.m11_list_subtitle, uiState.year),
                    onBack = onNavigateBack
                )
            }
        },
        bottomBar = { ListBottomBar(uiState, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.noPermission) {
                TaxNoPermission()
                return@Column
            }
            TaxBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            Filters(uiState, onEvent)
            Box(Modifier.weight(1f).fillMaxWidth()) { ListBody(uiState, onEvent) }
        }
    }
    uiState.sheet?.let { sheet ->
        val env = NewDeclarationSheetEnv(uiState.years, uiState.canManage, uiState.writeEnabled, uiState.isOnline, uiState.isReadOnly, uiState.scopeOf(sheet.year))
        NewDeclarationSheet(sheet, env) { onEvent(TaxDeclarationListUiEvent.OnSheet(it)) }
    }
    uiState.filterSheet?.let { FilterSheet(it, uiState, onEvent) }
}

/** Nút đáy: "Lập tờ khai" (người quản lý) hoặc "Xem thử tờ khai" (người chỉ xem); cả hai mở bảng S3b. */
@Composable
private fun ListBottomBar(uiState: TaxDeclarationListUiState, onEvent: (TaxDeclarationListUiEvent) -> Unit) {
    if (uiState.noPermission || !uiState.showBottomBar) return
    AppBottomActionBar {
        AppPrimaryButton(
            text = stringResource(if (uiState.canManage) R.string.m11_list_btn_create else R.string.m11_list_btn_preview),
            onClick = { onEvent(TaxDeclarationListUiEvent.OnSheet(SheetEvent.Open)) },
            enabled = uiState.bottomButtonEnabled,
            modifier = Modifier.fillMaxWidth().testTag("tax_list_new")
        )
    }
}

/** Bốn trạng thái của phần thân: lỗi chặn, rỗng (có hoặc không lọc), đang tải, danh sách. */
@Composable
private fun ListBody(uiState: TaxDeclarationListUiState, onEvent: (TaxDeclarationListUiEvent) -> Unit) {
    when {
        uiState.loadError != null && uiState.items.isEmpty() -> TaxLoadErrorState(
            error = uiState.loadError,
            title = stringResource(R.string.m11_list_error_title),
            onRetry = { onEvent(TaxDeclarationListUiEvent.OnRetry) }
        )
        uiState.isEmptyUnfiltered -> EmptyUnfiltered(uiState, onEvent)
        uiState.isEmptyFiltered -> ArtEmptyState(
            art = { EmptyArt(Icons.Default.SearchOff, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m11_list_filtered_empty),
            modifier = Modifier.fillMaxSize().testTag("tax_list_filtered_empty"),
            primary = {
                AppPrimaryButton(
                    text = stringResource(R.string.m11_list_clear_filter),
                    onClick = { onEvent(TaxDeclarationListUiEvent.OnClearFilters) }
                )
            }
        )
        !uiState.loaded -> DeclarationSkeleton(Modifier.padding(PosSpacing.l))
        else -> DeclarationList(uiState, onEvent)
    }
}

/**
 * Bộ lọc gọn một hàng cuộn ngang: chip năm (khi có từ hai năm), "Loại: …" và "Trạng thái: …" mở bảng chọn (nền Info khi đã lọc),
 * rồi "Xóa lọc" khi có lọc. Giảm khoảng 130dp so với ba hàng chip.
 */
@Composable
private fun Filters(uiState: TaxDeclarationListUiState, onEvent: (TaxDeclarationListUiEvent) -> Unit) {
    val all = stringResource(R.string.m11_list_all)
    val typeValue = TYPE_FILTERS.firstOrNull { it.first == uiState.typeFilter }?.second?.let { stringResource(it) } ?: all
    val statusValue = STATUS_FILTERS.firstOrNull { it.first == uiState.statusFilter }?.second?.let { stringResource(it) } ?: all
    Column(Modifier.padding(top = PosSpacing.s)) {
        if (uiState.years.size > 1) TaxYearChips(uiState.years, uiState.year, { onEvent(TaxDeclarationListUiEvent.OnYearSelected(it)) })
        Row(
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = PosSpacing.l)
        ) {
            PillChip(
                stringResource(R.string.m11_list_filter_type_chip, typeValue), uiState.typeFilter != null,
                { onEvent(TaxDeclarationListUiEvent.OnOpenFilterSheet(FilterKind.TYPE)) },
                trailingIcon = Icons.Default.ArrowDropDown
            )
            PillChip(
                stringResource(R.string.m11_list_filter_status_chip, statusValue), uiState.statusFilter != null,
                { onEvent(TaxDeclarationListUiEvent.OnOpenFilterSheet(FilterKind.STATUS)) },
                trailingIcon = Icons.Default.ArrowDropDown
            )
            if (uiState.hasFilter) PillChip(stringResource(R.string.m11_list_clear_filter), false, { onEvent(TaxDeclarationListUiEvent.OnClearFilters) })
        }
    }
}

/** Bảng chọn một giá trị lọc (loại hoặc trạng thái); chọn xong đóng bảng, hành vi lọc không đổi. */
@Composable
private fun FilterSheet(kind: FilterKind, uiState: TaxDeclarationListUiState, onEvent: (TaxDeclarationListUiEvent) -> Unit) {
    val all = stringResource(R.string.m11_list_all)
    AppBottomSheet(
        title = stringResource(if (kind == FilterKind.TYPE) R.string.m11_list_filter_type else R.string.m11_list_filter_status),
        onDismiss = { onEvent(TaxDeclarationListUiEvent.OnDismissFilterSheet) }
    ) {
        Column {
            if (kind == FilterKind.TYPE) {
                SheetOptionRow(all, uiState.typeFilter == null, { onTypePicked(onEvent, null) })
                TYPE_FILTERS.forEach { (type, label) -> SheetOptionRow(stringResource(label), uiState.typeFilter == type, { onTypePicked(onEvent, type) }) }
            } else {
                SheetOptionRow(all, uiState.statusFilter == null, { onStatusPicked(onEvent, null) })
                STATUS_FILTERS.forEach { (status, label) -> SheetOptionRow(stringResource(label), uiState.statusFilter == status, { onStatusPicked(onEvent, status) }) }
            }
        }
    }
}

private fun onTypePicked(onEvent: (TaxDeclarationListUiEvent) -> Unit, type: TaxPeriodType?) {
    onEvent(TaxDeclarationListUiEvent.OnTypeSelected(type))
    onEvent(TaxDeclarationListUiEvent.OnDismissFilterSheet)
}

private fun onStatusPicked(onEvent: (TaxDeclarationListUiEvent) -> Unit, status: DeclarationStatus?) {
    onEvent(TaxDeclarationListUiEvent.OnStatusSelected(status))
    onEvent(TaxDeclarationListUiEvent.OnDismissFilterSheet)
}

private val TYPE_FILTERS = listOf(
    TaxPeriodType.QUARTER to R.string.m11_list_type_quarter,
    TaxPeriodType.ANNUAL_NOTICE to R.string.m11_list_type_notice,
    TaxPeriodType.ANNUAL_SETTLEMENT to R.string.m11_list_type_settlement
)

private val STATUS_FILTERS = listOf(
    DeclarationStatus.DRAFT to R.string.m11_list_status_draft,
    DeclarationStatus.FINALIZED to R.string.m11_list_status_finalized,
    DeclarationStatus.SUBMITTED to R.string.m11_list_status_submitted
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeclarationList(uiState: TaxDeclarationListUiState, onEvent: (TaxDeclarationListUiEvent) -> Unit) {
    val listState = rememberLazyListState()
    LoadMoreOnNearEnd(
        listState = listState,
        hasMore = uiState.nextCursor != null && !uiState.loadMoreError,
        key = uiState.nextCursor
    ) { onEvent(TaxDeclarationListUiEvent.OnLoadMore) }
    PullToRefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = { onEvent(TaxDeclarationListUiEvent.OnRefresh) }) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(PosSpacing.l),
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxSize().testTag("tax_list")
        ) {
            // Khóa gồm số lần bổ sung: cùng kỳ có nhiều bản không được trùng khóa (trùng khóa làm LazyColumn văng).
            items(uiState.items, key = { it.id ?: "${it.taxYear}-${it.periodType}-${it.periodNo}-${it.amendmentNo}" }) { item ->
                DeclarationCard(
                    item = item,
                    superseded = item.id != null && item.id in uiState.supersededIds,
                    today = uiState.today,
                    onClick = { onEvent(TaxDeclarationListUiEvent.OnOpenItem(item)) }
                )
            }
            if (uiState.isLoadingMore) {
                item { Box(Modifier.fillMaxWidth().padding(PosSpacing.s), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            }
            if (uiState.loadMoreError) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.m11_list_load_more_error), style = MaterialTheme.typography.bodyMedium)
                        RetryButton(stringResource(R.string.m11_retry), { onEvent(TaxDeclarationListUiEvent.OnRetryLoadMore) })
                    }
                }
            }
        }
    }
}

/** Chưa có tờ khai nào: nút lập tờ khai đầu tiên (chỉ tax.manage; mờ khi hết hạn hoặc mất mạng). */
@Composable
private fun EmptyUnfiltered(uiState: TaxDeclarationListUiState, onEvent: (TaxDeclarationListUiEvent) -> Unit) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Description, CashflowKind.Neutral, badges = false) },
        title = stringResource(R.string.m11_list_empty_title, uiState.year),
        message = stringResource(if (uiState.canManage) R.string.m11_list_empty_message else R.string.m11_list_empty_view_only),
        modifier = Modifier.fillMaxSize().testTag("tax_list_empty"),
        primary = if (uiState.canManage) {
            {
                AppPrimaryButton(
                    text = stringResource(R.string.m11_list_empty_cta),
                    onClick = { onEvent(TaxDeclarationListUiEvent.OnSheet(SheetEvent.Open)) },
                    enabled = uiState.writeEnabled
                )
            }
        } else null
    )
}

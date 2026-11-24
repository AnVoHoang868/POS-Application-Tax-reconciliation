package com.pos.tax.reconciliation.ui.feature.tax.einvoice.list

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.ui.common.AppBottomSheet
import com.pos.tax.reconciliation.ui.common.AppDialog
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
import com.pos.tax.reconciliation.ui.common.SheetOptionRow
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.RegisterError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.EinvoiceSkeleton
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.RegistrationCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.list.components.SepayLinkButtons
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceKindRes
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.list.components.EinvoiceCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.messageRes
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M11-E1: danh sách hóa đơn điện tử. Thu state, bắt effect, điều hướng. */
@Composable
fun TaxEinvoiceListScreen(
    onNavigateBack: () -> Unit,
    onOpenEinvoice: (String) -> Unit,
    onOpenMissing: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenReconcile: () -> Unit,
    viewModel: TaxEinvoiceListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxEinvoiceListUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(TaxEinvoiceListUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxEinvoiceListUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is TaxEinvoiceListUiEffect.NavigateToEinvoice -> onOpenEinvoice(effect.id)
                TaxEinvoiceListUiEffect.NavigateToMissing -> onOpenMissing()
                TaxEinvoiceListUiEffect.NavigateToSetup -> onOpenSetup()
                TaxEinvoiceListUiEffect.NavigateToReconcile -> onOpenReconcile()
            }
        }
    }

    TaxEinvoiceListContent(uiState, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun TaxEinvoiceListContent(
    uiState: TaxEinvoiceListUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxEinvoiceListUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m11_einv_title),
                    subtitle = if (uiState.noPermission) null else stringResource(R.string.m11_einv_subtitle_year, uiState.year),
                    onBack = onNavigateBack
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.noPermission) {
                TaxNoPermission()
                return@Column
            }
            TaxBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            Box(Modifier.weight(1f).fillMaxWidth()) { ListBody(uiState, onEvent) }
        }
    }
    if (uiState.kindSheet) KindSheet(uiState, onEvent)
    uiState.registerDialog?.let { RegisterDialog(it, onEvent) }
}

/** Bốn trạng thái: lỗi chặn trang đầu, rỗng (có hoặc không lọc), khung xương, danh sách. */
@Composable
private fun ListBody(uiState: TaxEinvoiceListUiState, onEvent: (TaxEinvoiceListUiEvent) -> Unit) {
    when {
        uiState.loadError != null && uiState.items.isEmpty() -> Column(Modifier.fillMaxSize()) {
            FilterRow(uiState, onEvent)
            TaxLoadErrorState(
                error = uiState.loadError,
                title = stringResource(R.string.m11_einv_error_title),
                onRetry = { onEvent(TaxEinvoiceListUiEvent.OnRetry) }
            )
        }
        else -> EinvoiceList(uiState, onEvent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EinvoiceList(uiState: TaxEinvoiceListUiState, onEvent: (TaxEinvoiceListUiEvent) -> Unit) {
    val listState = rememberLazyListState()
    LoadMoreOnNearEnd(
        listState = listState,
        hasMore = uiState.nextCursor != null && !uiState.loadMoreError,
        key = uiState.nextCursor
    ) { onEvent(TaxEinvoiceListUiEvent.OnLoadMore) }
    PullToRefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = { onEvent(TaxEinvoiceListUiEvent.OnRefresh) }) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = PosSpacing.l),
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxSize().testTag("einv_list")
        ) {
            item(key = "registration") { RegistrationBlock(uiState, onEvent, Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.s)) }
            item(key = "filters") { FilterRow(uiState, onEvent) }
            if (uiState.loaded && uiState.items.isNotEmpty()) {
                item(key = "count") {
                    Text(
                        stringResource(R.string.m11_einv_loaded_count, uiState.items.size),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = PosSpacing.l)
                    )
                }
            }
            item(key = "missing") { MissingButton(onEvent) }
            item(key = "sepay_links") { SepayLinkButtons(uiState.canManage, onEvent) }
            when {
                !uiState.loaded -> item(key = "skeleton") { EinvoiceSkeleton(Modifier.padding(horizontal = PosSpacing.l).testTag("einv_loading")) }
                uiState.isEmptyUnfiltered -> item(key = "empty") { EmptyBlock(R.string.m11_einv_empty_title, R.string.m11_einv_empty_msg, "einv_empty") }
                uiState.isEmptyFiltered -> item(key = "empty_filtered") { EmptyFiltered(onEvent) }
                else -> {
                    items(uiState.items, key = { it.id }) { item ->
                        EinvoiceCard(
                            item = item, nowMillis = uiState.nowMillis,
                            onClick = { onEvent(TaxEinvoiceListUiEvent.OnOpenItem(item)) },
                            modifier = Modifier.padding(horizontal = PosSpacing.l)
                        )
                    }
                    if (uiState.isLoadingMore) {
                        item(key = "more") { Box(Modifier.fillMaxWidth().padding(PosSpacing.s), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    }
                    if (uiState.loadMoreError) {
                        item(key = "more_error") {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(R.string.m11_einv_load_more_error), style = MaterialTheme.typography.bodyMedium)
                                RetryButton(stringResource(R.string.m11_retry), { onEvent(TaxEinvoiceListUiEvent.OnRetryLoadMore) })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Thẻ nghĩa vụ: lỗi riêng của thẻ không chặn danh sách, chỉ một dòng nhỏ kèm "Thử lại". */
@Composable
private fun RegistrationBlock(uiState: TaxEinvoiceListUiState, onEvent: (TaxEinvoiceListUiEvent) -> Unit, modifier: Modifier) {
    when (val reg = uiState.registration) {
        RegistrationState.Loading -> Unit
        RegistrationState.Error -> Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.m11_einv_reg_load_error), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { onEvent(TaxEinvoiceListUiEvent.OnRetryRegistration) }, modifier = Modifier.heightIn(min = PosSize.touch)) {
                Text(stringResource(R.string.m11_retry))
            }
        }
        is RegistrationState.Loaded -> {
            val why = when {
                uiState.isReadOnly -> stringResource(R.string.m11_einv_why_read_only)
                !uiState.isOnline -> stringResource(R.string.m11_einv_why_offline)
                !reg.registration.taxCodePresent -> stringResource(R.string.m11_einv_reg_why_tax_code)
                else -> null
            }
            RegistrationCard(
                registration = reg.registration,
                modifier = modifier,
                onRegister = if (uiState.canManage) ({ onEvent(TaxEinvoiceListUiEvent.OnOpenRegisterDialog) }) else null,
                registerEnabled = uiState.writeEnabled && reg.registration.taxCodePresent,
                registerWhy = why
            )
        }
    }
}

/** Hàng bộ lọc một dòng cuộn ngang: chip trạng thái, chip loại mở bảng chọn, "Xóa lọc" khi có lọc. */
@Composable
private fun FilterRow(uiState: TaxEinvoiceListUiState, onEvent: (TaxEinvoiceListUiEvent) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = PosSpacing.l)
    ) {
        PillChip(stringResource(R.string.m11_einv_filter_all), uiState.statusFilter == null, { onEvent(TaxEinvoiceListUiEvent.OnStatusSelected(null)) }, height = PosSize.touch)
        STATUS_CHIPS.forEach { (status, label) ->
            PillChip(stringResource(label), uiState.statusFilter == status, { onEvent(TaxEinvoiceListUiEvent.OnStatusSelected(status)) }, height = PosSize.touch)
        }
        val kindLabel = uiState.kindFilter?.let { k -> einvoiceKindRes(k)?.let { stringResource(it) } ?: k.code }
        PillChip(
            label = if (kindLabel == null) stringResource(R.string.m11_einv_filter_kind_all) else stringResource(R.string.m11_einv_filter_kind_value, kindLabel),
            selected = uiState.kindFilter != null,
            onClick = { onEvent(TaxEinvoiceListUiEvent.OnOpenKindSheet) },
            height = PosSize.touch,
            trailingIcon = Icons.Default.ArrowDropDown
        )
        if (uiState.hasFilter) PillChip(stringResource(R.string.m11_einv_filter_clear), false, { onEvent(TaxEinvoiceListUiEvent.OnClearFilters) }, height = PosSize.touch)
    }
}

private val STATUS_CHIPS = listOf(
    EinvoiceDocStatus.PENDING to R.string.m11_einv_filter_pending,
    EinvoiceDocStatus.FAILED to R.string.m11_einv_filter_failed,
    EinvoiceDocStatus.ISSUED to R.string.m11_einv_filter_issued,
    EinvoiceDocStatus.CANCELLED to R.string.m11_einv_filter_cancelled
)

private val KIND_OPTIONS = listOf(EinvoiceKind.ORIGINAL, EinvoiceKind.ADJUSTMENT, EinvoiceKind.REPLACEMENT)

@Composable
private fun KindSheet(uiState: TaxEinvoiceListUiState, onEvent: (TaxEinvoiceListUiEvent) -> Unit) {
    fun pick(kind: EinvoiceKind?) {
        onEvent(TaxEinvoiceListUiEvent.OnKindSelected(kind))
        onEvent(TaxEinvoiceListUiEvent.OnDismissKindSheet)
    }
    AppBottomSheet(title = stringResource(R.string.m11_einv_filter_kind), onDismiss = { onEvent(TaxEinvoiceListUiEvent.OnDismissKindSheet) }) {
        Column {
            SheetOptionRow(stringResource(R.string.m11_einv_filter_all), uiState.kindFilter == null, { pick(null) })
            KIND_OPTIONS.forEach { kind ->
                SheetOptionRow(stringResource(einvoiceKindRes(kind) ?: R.string.m11_einv_unknown_code), uiState.kindFilter == kind, { pick(kind) })
            }
        }
    }
}

/** Nút văn bản sang màn "Hóa đơn bán thiếu hóa đơn điện tử"; luôn hiện với người có quyền xem. */
@Composable
private fun MissingButton(onEvent: (TaxEinvoiceListUiEvent) -> Unit) {
    TextButton(
        onClick = { onEvent(TaxEinvoiceListUiEvent.OnOpenMissing) },
        modifier = Modifier.padding(horizontal = PosSpacing.s).heightIn(min = PosSize.touch).testTag("einv_open_missing")
    ) {
        Icon(Icons.Default.Report, contentDescription = null)
        Text(stringResource(R.string.m11_einv_open_missing), modifier = Modifier.padding(start = PosSpacing.s))
    }
}

/** Rỗng không lọc: không có nút tạo (hóa đơn do hệ thống tạo tự động). */
@Composable
private fun EmptyBlock(titleRes: Int, messageRes: Int, tag: String) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.ReceiptLong, CashflowKind.Neutral, badges = false) },
        title = stringResource(titleRes),
        message = stringResource(messageRes),
        modifier = Modifier.fillMaxWidth().heightIn(min = EMPTY_MIN_HEIGHT).testTag(tag)
    )
}

@Composable
private fun EmptyFiltered(onEvent: (TaxEinvoiceListUiEvent) -> Unit) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.SearchOff, CashflowKind.Neutral, badges = false) },
        title = stringResource(R.string.m11_einv_empty_filtered),
        modifier = Modifier.fillMaxWidth().heightIn(min = EMPTY_MIN_HEIGHT).testTag("einv_filtered_empty"),
        primary = {
            AppPrimaryButton(stringResource(R.string.m11_einv_filter_clear), { onEvent(TaxEinvoiceListUiEvent.OnClearFilters) })
        }
    )
}

private val EMPTY_MIN_HEIGHT = PosSize.rowMin * 4

/** Hộp xác nhận đăng ký (W-E6): hủy là nút an toàn; lỗi hiện ngay trong hộp. */
@Composable
private fun RegisterDialog(state: RegisterDialogState, onEvent: (TaxEinvoiceListUiEvent) -> Unit) {
    AppDialog(
        title = stringResource(R.string.m11_einv_reg_dialog_title),
        onDismiss = { onEvent(TaxEinvoiceListUiEvent.OnDismissRegisterDialog) },
        confirmLabel = stringResource(R.string.m11_einv_reg_dialog_confirm),
        onConfirm = { onEvent(TaxEinvoiceListUiEvent.OnConfirmRegister) },
        dismissLabel = stringResource(R.string.m11_einv_reg_dialog_cancel),
        loading = state.loading
    ) {
        Text(stringResource(R.string.m11_einv_reg_dialog_msg), style = MaterialTheme.typography.bodyMedium)
        state.error?.let {
            Text(
                stringResource(it.messageRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = PosSpacing.s).testTag("einv_register_error")
            )
        }
    }
}

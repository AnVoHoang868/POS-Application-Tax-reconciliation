package com.pos.tax.reconciliation.ui.feature.tax.einvoice.missing

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceMissingRules
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.MissingEinvoice
import com.pos.tax.reconciliation.domain.model.tax.MissingReason
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.common.VnDateField
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxHeroAmountCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxSkeletonBlock
import com.pos.tax.reconciliation.ui.feature.tax.components.formatTaxMoney
import com.pos.tax.reconciliation.ui.feature.tax.components.isLargeFont
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.einvoiceTime
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M11-E3: hóa đơn bán thiếu hóa đơn điện tử. Thu state, bắt effect, điều hướng. */
@Composable
fun TaxEinvoiceMissingScreen(
    onNavigateBack: () -> Unit,
    onOpenEinvoice: (String) -> Unit,
    viewModel: TaxEinvoiceMissingViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxEinvoiceMissingUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(TaxEinvoiceMissingUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxEinvoiceMissingUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is TaxEinvoiceMissingUiEffect.NavigateToEinvoice -> onOpenEinvoice(effect.id)
            }
        }
    }

    TaxEinvoiceMissingContent(uiState, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun TaxEinvoiceMissingContent(
    uiState: TaxEinvoiceMissingUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxEinvoiceMissingUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m11_einv_miss_title),
                    subtitle = if (uiState.noPermission) null else stringResource(R.string.m11_einv_miss_subtitle, uiState.from.toDisplay(), uiState.to.toDisplay()),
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
            Box(Modifier.weight(1f).fillMaxWidth()) { Body(uiState, onEvent) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Body(uiState: TaxEinvoiceMissingUiState, onEvent: (TaxEinvoiceMissingUiEvent) -> Unit) {
    val report = uiState.report
    PullToRefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = { onEvent(TaxEinvoiceMissingUiEvent.OnRefresh) }) {
        LazyColumn(
            contentPadding = PaddingValues(PosSpacing.l),
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxSize().testTag("einv_missing")
        ) {
            item(key = "obligation") { ObligationAlert(report?.obligation) }
            item(key = "period") { PeriodCard(uiState, onEvent) }
            when {
                uiState.loadError != null && report == null -> item(key = "error") {
                    TaxLoadErrorState(
                        error = uiState.loadError,
                        title = stringResource(R.string.m11_einv_error_title),
                        onRetry = { onEvent(TaxEinvoiceMissingUiEvent.OnRetry) },
                        modifier = Modifier.heightIn(min = PosSize.rowMin * 4)
                    )
                }
                report == null -> item(key = "skeleton") { MissingSkeleton() }
                else -> {
                    item(key = "hero") { CountHero(uiState) }
                    if (report.truncated) item(key = "truncated") {
                        TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_einv_miss_truncated), modifier = Modifier.testTag("einv_missing_truncated"))
                    }
                    if (report.beforeRegistration > 0) item(key = "before_registration") {
                        TaxAlertCard(
                            ChipTone.Info, Icons.Default.Info,
                            stringResource(R.string.m11_einv_miss_before_registration, report.beforeRegistration, einvoiceTime(report.registeredSince)),
                            modifier = Modifier.testTag("einv_missing_before_registration")
                        )
                    }
                    if (uiState.isEmptyReport) item(key = "empty") { EmptyReport() }
                    else items(report.items, key = { it.invoiceId }) { row -> MissingRow(row, onEvent) }
                }
            }
        }
    }
}

/** Thẻ nghĩa vụ ở E3 theo `einvoice_status` của phản hồi; API này không trả hạn hay `overdue` nên không tự so ngày. */
@Composable
private fun ObligationAlert(status: EinvoiceStatus?) {
    if (status != EinvoiceStatus.REQUIRED_PENDING_REGISTRATION) return
    TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_einv_miss_reg_required), modifier = Modifier.testTag("einv_missing_obligation"))
}

/** Chọn kỳ: gập được (mở khi chưa có dữ liệu), hai ô ngày bằng bộ chọn, chip nhanh, nút Áp dụng. */
@Composable
private fun PeriodCard(uiState: TaxEinvoiceMissingUiState, onEvent: (TaxEinvoiceMissingUiEvent) -> Unit) {
    AppSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.touch)
                    .clickable(role = Role.Button) { onEvent(TaxEinvoiceMissingUiEvent.OnTogglePeriod) }.testTag("einv_period_toggle")
            ) {
                Text(
                    stringResource(R.string.m11_einv_miss_period, uiState.from.toDisplay(), uiState.to.toDisplay()),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
                )
                Icon(if (uiState.periodOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            if (uiState.periodOpen) PeriodFields(uiState, onEvent)
        }
    }
}

@Composable
private fun PeriodFields(uiState: TaxEinvoiceMissingUiState, onEvent: (TaxEinvoiceMissingUiEvent) -> Unit) {
    val error = uiState.rangeError?.let {
        stringResource(
            when (it) {
                RangeError.TooLong, RangeError.Server -> R.string.m11_einv_range_err_max
                RangeError.Future -> R.string.m11_einv_range_err_future
            }
        )
    }
    val fromField: @Composable (Modifier) -> Unit = { modifier ->
        VnDateField(
            label = stringResource(R.string.m11_einv_range_from), value = uiState.from, minDate = null, maxDate = uiState.to,
            onPicked = { onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(it)) }, modifier = modifier,
            minYear = EinvoiceMissingRules.MIN_YEAR
        )
    }
    val toField: @Composable (Modifier) -> Unit = { modifier ->
        VnDateField(
            label = stringResource(R.string.m11_einv_range_to), value = uiState.to, minDate = uiState.from, maxDate = uiState.today,
            onPicked = { onEvent(TaxEinvoiceMissingUiEvent.OnToPicked(it)) }, modifier = modifier, error = error,
            minYear = EinvoiceMissingRules.MIN_YEAR
        )
    }
    if (isLargeFont()) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) { fromField(Modifier.fillMaxWidth()); toField(Modifier.fillMaxWidth()) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), verticalAlignment = Alignment.Top) {
            fromField(Modifier.weight(1f)); toField(Modifier.weight(1f))
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        PillChip(stringResource(R.string.m11_einv_range_year), false, { onEvent(TaxEinvoiceMissingUiEvent.OnQuickRange(QuickRange.Year)) }, height = PosSize.touch)
        PillChip(stringResource(R.string.m11_einv_range_quarter), false, { onEvent(TaxEinvoiceMissingUiEvent.OnQuickRange(QuickRange.Quarter)) }, height = PosSize.touch)
        PillChip(stringResource(R.string.m11_einv_range_30d), false, { onEvent(TaxEinvoiceMissingUiEvent.OnQuickRange(QuickRange.Last30Days)) }, height = PosSize.touch)
    }
    AppOutlinedButton(
        text = stringResource(R.string.m11_einv_range_apply),
        onClick = { onEvent(TaxEinvoiceMissingUiEvent.OnApply) },
        enabled = uiState.applyEnabled,
        legibleDisabled = true,
        modifier = Modifier.fillMaxWidth().testTag("einv_apply")
    )
}

/** Hero đếm: số hóa đơn chưa có hóa đơn điện tử; Error khi còn, Success khi đã đủ. */
@Composable
private fun CountHero(uiState: TaxEinvoiceMissingUiState) {
    TaxHeroAmountCard(
        label = stringResource(R.string.m11_einv_miss_count_label),
        amount = uiState.count.toString(),
        tone = if (uiState.count > 0) ChipTone.Error else ChipTone.Success,
        modifier = Modifier.testTag("einv_missing_count")
    )
}

@Composable
private fun EmptyReport() {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.CheckCircle, CashflowKind.Income, badges = false) },
        title = stringResource(R.string.m11_einv_miss_empty_title),
        message = stringResource(R.string.m11_einv_miss_empty_msg),
        modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin * 4).testTag("einv_missing_empty")
    )
}

/**
 * Một hóa đơn bán thiếu hóa đơn điện tử: mã, chip lý do, câu giải thích, thời điểm hoàn tất và số tiền. Chỉ hàng có
 * `einvoice_id` mới chạm được (sang chi tiết); hàng NO_EINVOICE không có gì để mở nên không chạm, không mũi tên.
 */
@Composable
private fun MissingRow(row: MissingEinvoice, onEvent: (TaxEinvoiceMissingUiEvent) -> Unit) {
    val (chipText, tone) = reasonChip(row)
    val colors = statusTone(tone)
    AppSurfaceCard(
        modifier = Modifier.fillMaxWidth().testTag(if (row.canOpen) "einv_missing_row_open" else "einv_missing_row"),
        onClick = if (row.canOpen) ({ onEvent(TaxEinvoiceMissingUiEvent.OnOpenItem(row)) }) else null
    ) {
        Row(Modifier.heightIn(min = PosSize.rowMin).fillMaxWidth()) {
            Box(Modifier.width(PosSize.accentBar).fillMaxHeight().background(colors.accent))
            Column(Modifier.weight(1f).padding(PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                    Text(row.invoiceCode, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    AppStatusChip(chipText, tone, icon = if (tone == ChipTone.Error) Icons.Default.ErrorOutline else null, accessible = true)
                }
                Text(reasonMessage(row), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                    Text(
                        stringResource(R.string.m11_einv_miss_completed, einvoiceTime(row.completedAt)),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                    )
                    MoneyText(formatTaxMoney(row.paymentAmount, ""), MoneyTextStyles.medium(), MaterialTheme.colorScheme.onSurface, autoSize = true, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Chip lý do; mã lạ hiện nguyên mã với tông trung tính. */
@Composable
private fun reasonChip(row: MissingEinvoice): Pair<String, ChipTone> = when (row.reason) {
    MissingReason.NO_EINVOICE -> stringResource(R.string.m11_einv_miss_chip_no_einvoice) to ChipTone.Warning
    MissingReason.PENDING -> stringResource(R.string.m11_einv_status_pending) to ChipTone.Warning
    MissingReason.FAILED -> stringResource(R.string.m11_einv_status_failed) to ChipTone.Error
    MissingReason.CANCELLED -> stringResource(R.string.m11_einv_status_cancelled) to ChipTone.Neutral
    MissingReason.OUTCOME_UNKNOWN -> stringResource(R.string.m11_einv_stage_unknown) to ChipTone.Warning
    MissingReason.UNKNOWN -> row.reasonCode to ChipTone.Neutral
}

@Composable
private fun reasonMessage(row: MissingEinvoice): String = when (row.reason) {
    MissingReason.NO_EINVOICE -> stringResource(R.string.m11_einv_miss_msg_no_einvoice)
    MissingReason.PENDING -> stringResource(R.string.m11_einv_miss_msg_pending, row.attempt)
    MissingReason.FAILED -> row.errorMessage?.takeIf { it.isNotBlank() } ?: stringResource(R.string.m11_einv_status_failed)
    MissingReason.CANCELLED -> stringResource(R.string.m11_einv_miss_msg_cancelled)
    MissingReason.OUTCOME_UNKNOWN -> stringResource(R.string.m11_einv_miss_msg_unknown)
    MissingReason.UNKNOWN -> row.errorMessage.orEmpty()
}

@Composable
private fun MissingSkeleton() {
    val loading = stringResource(R.string.m11_loading)
    SkeletonScope {
        Column(
            Modifier.fillMaxWidth().testTag("einv_missing_loading").semantics { contentDescription = loading },
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m)
        ) {
            TaxSkeletonBlock(HERO_HEIGHT, Modifier.fillMaxWidth(), PosRadius.card)
            repeat(ROWS) { TaxSkeletonBlock(ROW_HEIGHT, Modifier.fillMaxWidth(), PosRadius.card) }
        }
    }
}
private val HERO_HEIGHT = 140.dp
private val ROW_HEIGHT = 96.dp
private const val ROWS = 4

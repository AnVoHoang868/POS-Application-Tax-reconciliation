package com.pos.tax.reconciliation.ui.feature.reconciliation

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.DashboardAccount
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.ShimmerBlock
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodChipsRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodRangeSheet
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFormat
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.overview.ImportHint
import com.pos.tax.reconciliation.ui.feature.reconciliation.overview.OverviewTile
import com.pos.tax.reconciliation.ui.feature.reconciliation.overview.ReconOverviewUiEffect
import com.pos.tax.reconciliation.ui.feature.reconciliation.overview.ReconOverviewUiEvent
import com.pos.tax.reconciliation.ui.feature.reconciliation.overview.ReconOverviewUiState
import com.pos.tax.reconciliation.ui.feature.reconciliation.overview.ReconOverviewViewModel
import com.pos.tax.reconciliation.ui.feature.reconciliation.overview.TodoLaunch
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.NoPermissionContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PlanUnsupportedContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconBanners
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconErrorBlock
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import com.pos.tax.reconciliation.ui.theme.successContent
import com.pos.tax.reconciliation.ui.theme.warningContent

/**
 * M10-S2 Tổng quan: nội dung tab "Đối soát" của Dashboard. Tab nằm trong Scaffold của Dashboard nên không bọc Scaffold
 * riêng. Hiển thị theo `reconciliation.manage`, biểu ngữ chỉ đọc và mất mạng, đủ bốn trạng thái (tải, rỗng, lỗi, có số).
 */
@Composable
fun ReconciliationScreen(
    onOpenImport: (accountId: String?) -> Unit,
    onOpenTodo: (TodoLaunch) -> Unit,
    onOpenUnverified: () -> Unit,
    onOpenManual: () -> Unit,
    onOpenAccounts: () -> Unit,
    onGoHome: () -> Unit,
    viewModel: ReconOverviewViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    LaunchedEffect(online) { viewModel.onEvent(ReconOverviewUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(ReconOverviewUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ReconOverviewUiEffect.NavigateToImport -> onOpenImport(effect.accountId)
                is ReconOverviewUiEffect.NavigateToTodo -> onOpenTodo(effect.launch)
                ReconOverviewUiEffect.NavigateToUnverified -> onOpenUnverified()
                ReconOverviewUiEffect.NavigateToManual -> onOpenManual()
                ReconOverviewUiEffect.NavigateToAccounts -> onOpenAccounts()
            }
        }
    }
    ReconciliationContent(state = state, onEvent = viewModel::onEvent, onGoHome = onGoHome)
}

@Composable
fun ReconciliationContent(
    state: ReconOverviewUiState,
    onEvent: (ReconOverviewUiEvent) -> Unit,
    onGoHome: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        ReconBanners(isReadOnly = state.isReadOnly, isOnline = state.isOnline)
        when {
            state.planUnsupported -> PlanUnsupportedContent(onBack = onGoHome)
            !state.permissionsLoaded -> LoadingState()
            !state.canUse -> NoPermissionContent(onBack = onGoHome)
            else -> OverviewBody(state, onEvent)
        }
    }
    state.periodDraft?.let { draft ->
        PeriodRangeSheet(
            draft = draft,
            today = state.today,
            onFromPicked = { onEvent(ReconOverviewUiEvent.OnDraftFromPicked(it)) },
            onToPicked = { onEvent(ReconOverviewUiEvent.OnDraftToPicked(it)) },
            onApply = { onEvent(ReconOverviewUiEvent.OnApplyPeriod) },
            onDismiss = { onEvent(ReconOverviewUiEvent.OnDismissPeriodSheet) }
        )
    }
}

@Composable
private fun OverviewBody(state: ReconOverviewUiState, onEvent: (ReconOverviewUiEvent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp)
            .padding(bottom = LocalContentBottomInset.current + 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppPrimaryButton(
                text = stringResource(R.string.recon_hub_btn_import),
                enabled = state.importEnabled && !state.loading,
                onClick = { onEvent(ReconOverviewUiEvent.OnImportClicked) }
            )
            // Nhập tay một giao dịch (UC-M10-03): thao tác ghi nên mờ khi chỉ đọc hoặc mất mạng.
            TextButton(
                onClick = { onEvent(ReconOverviewUiEvent.OnManualClicked) },
                enabled = state.importEnabled && !state.loading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.recon_hub_manual_link)) }
            state.importHint?.let {
                Text(
                    text = stringResource(if (it == ImportHint.OFFLINE) R.string.recon_imp_hint_offline else R.string.recon_imp_hint_expired),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        val dashboard = state.dashboard
        val noDataAtAll = dashboard != null && state.showEmpty && state.error == null && !state.loading
        // Chip kỳ dùng được ở mọi trạng thái (tải, lỗi, có số) trừ khi cửa hàng chưa có dữ liệu nào.
        if (!noDataAtAll) {
            PeriodChipsRow(filter = state.period, onSelect = { onEvent(ReconOverviewUiEvent.OnPeriodSelected(it)) })
        }
        when {
            state.loading -> OverviewSkeleton()
            state.error != null -> Column(Modifier.padding(horizontal = 16.dp)) {
                ReconErrorBlock(message = stringResource(errorMessageRes(state.error))) {
                    ReconOutlinedAction(
                        text = stringResource(R.string.recon_common_retry),
                        onClick = { onEvent(ReconOverviewUiEvent.OnRetry) }
                    )
                }
            }
            noDataAtAll -> OverviewEmpty(
                importEnabled = state.importEnabled,
                onImport = { onEvent(ReconOverviewUiEvent.OnImportClicked) }
            )
            dashboard != null -> {
                if (state.showFilterEmpty) FilterEmptyNote(onClear = { onEvent(ReconOverviewUiEvent.OnClearFilter) })
                LastImportSection(dashboard, state, onEvent)
                SummaryTiles(dashboard, onEvent)
                UnverifiedRow(dashboard, onClick = { onEvent(ReconOverviewUiEvent.OnUnverifiedClicked) })
                BalanceSection(dashboard, state, onEvent)
            }
        }
    }
}

private fun errorMessageRes(issue: ReconIssue?): Int = when (issue) {
    ReconIssue.NETWORK -> R.string.recon_err_network
    ReconIssue.PERMISSION_DENIED -> R.string.recon_common_no_permission
    else -> R.string.recon_hub_load_error
}

@Composable
private fun OverviewSkeleton() {
    SkeletonScope {
        Column(
            Modifier.padding(horizontal = 16.dp).testTag("recon_skeleton"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShimmerBlock(Modifier.fillMaxWidth().height(72.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShimmerBlock(Modifier.weight(1f).height(96.dp))
                ShimmerBlock(Modifier.weight(1f).height(96.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShimmerBlock(Modifier.weight(1f).height(96.dp))
                ShimmerBlock(Modifier.weight(1f).height(96.dp))
            }
            ShimmerBlock(Modifier.fillMaxWidth().height(56.dp))
            ShimmerBlock(Modifier.fillMaxWidth().height(120.dp))
        }
    }
}

/** Chưa có sao kê nào: icon, tiêu đề, hướng dẫn bước tiếp và nút "Nhập sao kê". */
@Composable
private fun OverviewEmpty(importEnabled: Boolean, onImport: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Icon(
            Icons.Default.AccountBalance,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = stringResource(R.string.recon_hub_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.recon_hub_empty_message),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AppPrimaryButton(
            text = stringResource(R.string.recon_hub_btn_import),
            enabled = importEnabled,
            onClick = onImport
        )
        Text(
            text = stringResource(R.string.recon_hub_untouched_note),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FilterEmptyNote(onClear: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Text(
            text = stringResource(R.string.recon_hub_filter_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.recon_common_clear_filter))
        }
    }
}

/** Thẻ "Lần nhập gần nhất" cho từng tài khoản BANK; quá hạn thì cảnh báo vàng kèm nhãn chữ. */
@Composable
private fun LastImportSection(
    dashboard: ReconDashboard,
    state: ReconOverviewUiState,
    onEvent: (ReconOverviewUiEvent) -> Unit
) {
    if (dashboard.accounts.isEmpty()) return
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.recon_hub_last_import_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        dashboard.accounts.forEach { account ->
            val overdue = account.importOverdue || account.lastImportAtIso == null
            AppSurfaceCard(
                tone = if (overdue) SemanticWarning.copy(alpha = 0.14f) else null,
                onClick = if (state.importEnabled) ({ onEvent(ReconOverviewUiEvent.OnAccountImportClicked(account.accountId)) }) else null
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(account.accountName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    val days = ReconFormat.daysSince(account.lastImportAtIso, state.nowMillis)
                    if (account.lastImportAtIso != null && days != null) {
                        Text(
                            text = stringResource(
                                R.string.recon_hub_last_import_value,
                                ReconFormat.dateTime(account.lastImportAtIso),
                                days
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (overdue) {
                        AppStatusChip(
                            text = if (account.lastImportAtIso == null) stringResource(R.string.recon_hub_last_import_never)
                            else stringResource(R.string.recon_hub_last_import_overdue, dashboard.importWarningDays),
                            tone = ChipTone.Warning,
                            icon = Icons.Default.Warning
                        )
                    }
                }
            }
        }
    }
}

/** Lưới 2x2: Đã khớp (chỉ thông tin), Lệch tiền, Chưa khớp, Chờ xử lý (kèm tiền chờ xử lý). */
@Composable
private fun SummaryTiles(dashboard: ReconDashboard, onEvent: (ReconOverviewUiEvent) -> Unit) {
    val c = dashboard.counts
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryTile(
                label = stringResource(R.string.recon_hub_card_matched),
                value = c.matched + c.manualConfirmed,
                detail = stringResource(R.string.recon_hub_card_matched_manual, c.manualConfirmed),
                accent = successContent(),
                modifier = Modifier.weight(1f),
                onClick = null
            )
            SummaryTile(
                label = stringResource(R.string.recon_hub_card_diff),
                value = c.underpaid + c.overpaid,
                detail = stringResource(R.string.recon_hub_card_diff_detail, c.underpaid, c.overpaid),
                accent = warningContent(),
                modifier = Modifier.weight(1f),
                onClick = { onEvent(ReconOverviewUiEvent.OnTileClicked(OverviewTile.DIFF)) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryTile(
                label = stringResource(R.string.recon_hub_card_unmatched),
                value = c.unmatched,
                detail = null,
                accent = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                onClick = { onEvent(ReconOverviewUiEvent.OnTileClicked(OverviewTile.UNMATCHED)) }
            )
            SummaryTile(
                label = stringResource(R.string.recon_hub_card_pending),
                value = dashboard.pendingCount,
                detail = stringResource(R.string.recon_hub_card_pending_amount, ReconFormat.money(dashboard.pendingAmount)),
                accent = warningContent(),
                modifier = Modifier.weight(1f),
                onClick = { onEvent(ReconOverviewUiEvent.OnTileClicked(OverviewTile.PENDING)) }
            )
        }
    }
}

/** Thẻ số liệu cao >= 96dp, có nhãn chữ. [onClick] null: chỉ thông tin (không gợn sóng, không vào thứ tự tab). */
@Composable
private fun SummaryTile(
    label: String,
    value: Int,
    detail: String?,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?
) {
    AppSurfaceCard(modifier = modifier, onClick = onClick) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportLabels.formatCount(value),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Hàng "Chưa thấy tiền về": hiện số khoản và chú thích; chạm cả hàng mở S4 (chỉ đọc, mở được cả khi thuê bao hết hạn).
 */
@Composable
private fun UnverifiedRow(dashboard: ReconDashboard, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("recon_unverified_row"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        ) {
            Text(
                text = stringResource(R.string.recon_hub_unverified_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (dashboard.unverifiedCount > 0) {
                AppStatusChip(text = dashboard.unverifiedCount.toString(), tone = ChipTone.Warning)
            } else {
                Text(
                    text = dashboard.unverifiedCount.toString(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp).size(24.dp)
            )
        }
        Text(
            text = stringResource(R.string.recon_hub_unverified_desc, dashboard.graceHours),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Số dư theo tài khoản: sổ sách, theo sao kê (có thể không có), chênh lệch. Không có nút đồng bộ số dư. */
@Composable
private fun BalanceSection(
    dashboard: ReconDashboard,
    state: ReconOverviewUiState,
    onEvent: (ReconOverviewUiEvent) -> Unit
) {
    if (dashboard.accounts.isEmpty()) return
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.recon_hub_balance_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        dashboard.accounts.forEach { BalanceCard(it, state.canOpenAccounts, onEvent) }
    }
}

@Composable
private fun BalanceCard(account: DashboardAccount, canOpenAccounts: Boolean, onEvent: (ReconOverviewUiEvent) -> Unit) {
    AppSurfaceCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(account.accountName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            BalanceLine(stringResource(R.string.recon_hub_balance_book), ReconFormat.money(account.bookBalance))
            val statement = account.statementBalance
            if (statement == null) {
                Text(
                    text = stringResource(R.string.recon_hub_balance_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                BalanceLine(stringResource(R.string.recon_hub_balance_statement), ReconFormat.money(statement))
                account.statementBalanceAtIso?.let {
                    Text(
                        text = stringResource(R.string.recon_hub_balance_statement_at, ReconFormat.dateTime(it)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val diff = account.difference ?: (statement - account.bookBalance)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BalanceLine(
                        label = stringResource(R.string.recon_hub_balance_diff),
                        value = ReconFormat.signedMoney(diff),
                        modifier = Modifier.weight(1f)
                    )
                    AppStatusChip(
                        text = stringResource(if (diff == 0L) R.string.recon_hub_balance_ok else R.string.recon_hub_balance_off),
                        tone = if (diff == 0L) ChipTone.Success else ChipTone.Warning
                    )
                }
                if (diff != 0L) {
                    Text(
                        text = stringResource(R.string.recon_hub_diff_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (canOpenAccounts) {
                        TextButton(
                            onClick = { onEvent(ReconOverviewUiEvent.OnAdjustFundClicked) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.recon_hub_adjust_link)) }
                    }
                }
            }
            Text(
                text = stringResource(R.string.recon_hub_untouched_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BalanceLine(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

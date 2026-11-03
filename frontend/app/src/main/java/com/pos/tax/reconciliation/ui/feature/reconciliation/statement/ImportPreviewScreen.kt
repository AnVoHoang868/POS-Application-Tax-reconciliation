package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ResultCountsCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.SecureWindowEffect
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.BalanceCheckCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.InvalidRowsCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.InvalidRowsSheet
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingUsedCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.NoPermissionContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PlanUnsupportedContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PreviewInfoCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PreviewStatsGrid
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PreviewWarnings
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconBanners
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconErrorBlock
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.StepLabel
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.TargetAccountCard

/** M10-S1 bước xem trước (dry-run): số liệu, dòng lỗi, kiểm chuỗi số dư; rồi "Ghi và đối soát" với hộp xác nhận hai bước. */
@Composable
fun ImportPreviewScreen(
    viewModel: StatementImportViewModel,
    onNavigateBack: () -> Unit,
    onOpenResult: () -> Unit,
    onOpenMapping: () -> Unit,
    onBackToPick: () -> Unit,
    onExit: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }

    // Có tên đối tác và nội dung ở bước sau; màn xem trước chặn chụp màn hình theo quyết định đã chốt.
    SecureWindowEffect()
    LaunchedEffect(online) { viewModel.onEvent(StatementImportUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) { viewModel.onEvent(StatementImportUiEvent.OnPreviewScreenOpened) }
    // Đang đọc tệp thì Back là Hủy: ngắt lời gọi mạng (xem trước không ghi gì nên hủy được).
    BackHandler(enabled = state.previewLoading) { viewModel.onEvent(StatementImportUiEvent.OnCancelPreview) }
    // Đang ghi thì Back bị bỏ qua: không rời màn khi chưa biết kết quả.
    BackHandler(enabled = state.committing) { }
    StatementImportEffects(
        effects = viewModel.uiEffect,
        snackbarHostState = snackbarHostState,
        onLaunchPicker = {},
        onOpenPreview = {},
        onBackToPick = onBackToPick,
        onOpenAccounts = {},
        onExit = onExit,
        onOpenResult = onOpenResult,
        onOpenMapping = onOpenMapping
    )

    ImportPreviewContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack
    )
}

@Composable
fun ImportPreviewContent(
    state: StatementImportUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (StatementImportUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val preview = state.preview
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.recon_prev_title),
                    subtitle = stringResource(R.string.recon_prev_subtitle),
                    onBack = {
                        when {
                            state.committing -> Unit
                            state.previewLoading -> onEvent(StatementImportUiEvent.OnCancelPreview)
                            else -> onNavigateBack()
                        }
                    },
                    bottomPadding = 16.dp
                )
            }
        },
        bottomBar = { if (preview != null && state.previewFailure == null) CommitBottomBar(state, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ReconBanners(isReadOnly = state.isReadOnly, isOnline = state.isOnline)
            when {
                state.planUnsupported -> PlanUnsupportedContent(onBack = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) })
                !state.permissionsLoaded -> LoadingState()
                !state.canUse -> NoPermissionContent(onBack = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) })
                state.previewLoading -> ReadingContent(onCancel = { onEvent(StatementImportUiEvent.OnCancelPreview) })
                preview == null && state.previewFailure == null -> LoadingState()
                else -> PreviewBody(state, preview, onEvent, Modifier.weight(1f))
            }
        }
    }
    StatementImportDialogs(state, onEvent)
    CommitConfirmDialog(state, onEvent)
    if (state.invalidSheetOpen && preview != null) {
        InvalidRowsSheet(rows = preview.invalidRows, onDismiss = { onEvent(StatementImportUiEvent.OnDismissAllInvalidRows) })
    }
}

/** Đang tải: vòng xoay giữa màn, "Đang đọc tệp…" và nút Hủy luôn hiện (>= 48dp). */
@Composable
private fun ReadingContent(onCancel: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp).testTag("recon_loading"), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.recon_imp_reading),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            ReconOutlinedAction(text = stringResource(R.string.recon_common_cancel), onClick = onCancel)
        }
    }
}

@Composable
private fun PreviewBody(
    state: StatementImportUiState,
    preview: ImportPreview?,
    onEvent: (StatementImportUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val account = state.selectedAccount
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StepLabel(stringResource(R.string.recon_imp_step_preview, state.totalSteps, state.totalSteps))
        TargetAccountCard(
            account = account,
            state = state,
            preview = preview,
            onEdit = { onEvent(StatementImportUiEvent.OnBackToPickClicked) }
        )
        // Bản xem trước dùng cột người dùng đã chọn: hiện trạng thái lưu cấu hình và "Chọn lại cột".
        if (state.usesManualMapping && preview != null && state.previewFailure == null) {
            MappingUsedCard(state = state, onEvent = onEvent)
        }
        val failure = state.previewFailure
        if (failure != null) {
            FailureBlock(failure, account?.name, state, onEvent)
        } else if (preview != null) {
            PreviewResult(state, preview, onEvent)
        }
    }
}

/** Khối chặn theo mã lỗi (thiết kế M10 mục 3.8). Khi có khối này, các khối số liệu ẩn đi. */
@Composable
private fun FailureBlock(
    failure: ImportFailure,
    accountName: String?,
    state: StatementImportUiState,
    onEvent: (StatementImportUiEvent) -> Unit
) {
    ReconErrorBlock(message = failure.previewMessage(accountName)) {
        when (failure.issue) {
            ImportIssue.ACCOUNT_MISMATCH -> {
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_prev_err_change_account),
                    onClick = { onEvent(StatementImportUiEvent.OnBackToPickClicked) }
                )
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_prev_pick_other_file),
                    onClick = { onEvent(StatementImportUiEvent.OnBackToPickClicked) }
                )
            }
            ImportIssue.BALANCE_MISMATCH -> ReconOutlinedAction(
                text = stringResource(R.string.recon_prev_pick_other_file),
                onClick = { onEvent(StatementImportUiEvent.OnBackToPickClicked) }
            )
            else -> {
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_common_retry),
                    enabled = state.canPreview,
                    onClick = { onEvent(StatementImportUiEvent.OnRetryPreview) }
                )
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_prev_pick_other_file),
                    onClick = { onEvent(StatementImportUiEvent.OnBackToPickClicked) }
                )
            }
        }
    }
}

@Composable
private fun PreviewResult(
    state: StatementImportUiState,
    preview: ImportPreview,
    onEvent: (StatementImportUiEvent) -> Unit
) {
    when {
        // Tệp đã nhập trước đó (UI-15): không phải lỗi, thay khối số liệu bằng thẻ thông tin.
        preview.isAllDuplicate -> {
            PreviewInfoCard(stringResource(R.string.recon_prev_all_duplicate))
            PickOtherFile(onEvent)
        }
        preview.hasNothingUsable -> {
            PreviewInfoCard(stringResource(R.string.recon_prev_empty))
            PickOtherFile(onEvent)
        }
        else -> {
            PreviewStatsGrid(preview)
            // Kết quả khớp dự kiến (backend pha 2 trả số thật): chỉ tính tiền vào, tiền ra chỉ được lưu.
            preview.expectedResults?.let { expected ->
                ResultCountsCard(
                    title = stringResource(R.string.recon_prev_expected_title),
                    counts = expected,
                    note = stringResource(R.string.recon_prev_expected_note),
                    footer = if (expected.needAction > 0) stringResource(R.string.recon_prev_expected_need_action) else null
                )
            }
            BalanceCheckCard(
                preview = preview,
                confirmed = state.balanceConfirmed,
                onConfirmChange = { onEvent(StatementImportUiEvent.OnBalanceConfirmToggled(it)) },
                enabled = !state.committing && state.commitFailure == null
            )
        }
    }
    PreviewWarnings(preview.warnings)
    if (preview.invalidRows.isNotEmpty()) {
        InvalidRowsCard(
            rows = preview.invalidRows,
            confirmed = state.invalidConfirmed,
            onConfirmChange = { onEvent(StatementImportUiEvent.OnInvalidConfirmToggled(it)) },
            onShowAll = { onEvent(StatementImportUiEvent.OnShowAllInvalidRows) },
            enabled = !state.committing && state.commitFailure == null
        )
    }
    Text(
        text = stringResource(R.string.recon_prev_balance_untouched),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun PickOtherFile(onEvent: (StatementImportUiEvent) -> Unit) {
    ReconOutlinedAction(
        text = stringResource(R.string.recon_prev_pick_other_file),
        onClick = { onEvent(StatementImportUiEvent.OnBackToPickClicked) }
    )
}

/**
 * Thanh đáy: nút "Ghi và đối soát" chỉ bật khi đủ điều kiện (thiết kế 3.6); dòng gợi ý nêu lý do mờ đầu tiên. Khi ghi bị
 * lỗi tạm thời (mất mạng, đang có lần nhập khác, hàng đợi đầy), thanh đáy thành khối lỗi có "Thử lại": gửi lại cùng
 * `import_batch_id` và cùng tệp, máy chủ không ghi lần hai.
 */
@Composable
private fun CommitBottomBar(state: StatementImportUiState, onEvent: (StatementImportUiEvent) -> Unit) {
    AppBottomActionBar {
        val failure = state.commitFailure
        if (failure != null) {
            ReconErrorBlock(message = failure.commitMessage()) {
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_common_retry),
                    enabled = state.canRetryCommit,
                    onClick = { onEvent(StatementImportUiEvent.OnRetryCommit) }
                )
                ReconOutlinedAction(
                    text = stringResource(R.string.recon_res_btn_hub),
                    onClick = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) }
                )
            }
        } else {
            state.commitHint?.let { hint ->
                if (hint != CommitHint.BLOCKED) {
                    Text(
                        text = stringResource(commitHintRes(hint)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            AppPrimaryButton(
                text = stringResource(R.string.recon_prev_btn_commit),
                enabled = state.canCommit,
                loading = state.committing,
                onClick = { onEvent(StatementImportUiEvent.OnCommitClicked) }
            )
        }
    }
}

@androidx.annotation.StringRes
internal fun commitHintRes(hint: CommitHint): Int = when (hint) {
    CommitHint.BLOCKED -> R.string.recon_prev_hint_blocked
    CommitHint.NO_NEW_ROWS -> R.string.recon_prev_hint_no_new_rows
    CommitHint.BALANCE_CHECK -> R.string.recon_prev_hint_skipped_check
    CommitHint.INVALID_CHECK -> R.string.recon_prev_hint_invalid_check
    CommitHint.OFFLINE -> R.string.recon_prev_hint_offline
    CommitHint.EXPIRED -> R.string.recon_prev_hint_expired
}

/**
 * Hộp xác nhận hai bước trước khi ghi (AC-M10-7): nêu tên tài khoản (chữ lớn, đậm), số dòng sẽ ghi và cảnh báo không hoàn
 * tác. "Quay lại" là nút an toàn bên trái; không dùng nút đỏ. Đang gửi: hộp khóa, không đóng được.
 */
@Composable
private fun CommitConfirmDialog(state: StatementImportUiState, onEvent: (StatementImportUiEvent) -> Unit) {
    val preview = state.preview
    if (!state.commitConfirmOpen || preview == null) return
    val account = state.selectedAccount
    AppDialog(
        title = stringResource(R.string.recon_prev_confirm_title),
        onDismiss = { onEvent(StatementImportUiEvent.OnCommitConfirmDismissed) },
        dismissLabel = stringResource(R.string.recon_prev_confirm_back),
        confirmLabel = stringResource(R.string.recon_prev_confirm_ok),
        onConfirm = { onEvent(StatementImportUiEvent.OnCommitConfirmed) },
        loading = state.committing
    ) {
        // "Tên tài khoản · ******6789": chỉ 4 số cuối, chuỗi định dạng nằm trong tài nguyên.
        val accountLabel = account?.last4?.let { stringResource(R.string.recon_common_account_masked, account.name, it) }
            ?: account?.name.orEmpty()
        Text(
            text = stringResource(R.string.recon_prev_confirm_account, accountLabel),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        DialogMessage(
            stringResource(
                R.string.recon_prev_confirm_rows,
                preview.newRows, preview.duplicateRows, preview.invalidRows.size
            )
        )
        DialogMessage(stringResource(R.string.recon_prev_confirm_credit_rows, preview.creditRows))
        DialogMessage(stringResource(R.string.recon_prev_confirm_warning))
        if (state.committing) {
            Text(
                text = stringResource(R.string.recon_prev_committing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** Thông báo lỗi của lần ghi (khối lỗi trên thanh đáy). Không hiện nội dung tệp. */
@Composable
private fun ImportFailure.commitMessage(): String = when (issue) {
    ImportIssue.NETWORK -> stringResource(R.string.recon_prev_net_error)
    else -> stringResource(ImportLabels.transientRes(issue) ?: R.string.recon_err_generic)
}

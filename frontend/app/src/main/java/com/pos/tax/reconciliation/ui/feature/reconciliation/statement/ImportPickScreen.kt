package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFormat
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
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.AccountSection
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.FileSection
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.NoPermissionContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PlanUnsupportedContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconBanners
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.StepLabel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Các loại MIME gợi ý cho bộ chọn tệp hệ thống. Đuôi tệp mới là cổng kiểm thật (StatementFileRules). */
private val PICKER_MIME_TYPES = arrayOf(
    StatementFormat.XLSX.mimeType,
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "application/vnd.ms-excel",
    "text/plain",
    "application/octet-stream"
)

/** M10-S1 bước 1: chọn tài khoản BANK và tệp sao kê. Không xin quyền bộ nhớ: dùng Storage Access Framework. */
@Composable
fun ImportPickScreen(
    viewModel: StatementImportViewModel,
    onNavigateBack: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenAccounts: () -> Unit,
    onExit: () -> Unit,
    onOpenMapping: () -> Unit,
    onOpenManual: () -> Unit = {},
    preselectAccountId: String? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onEvent(StatementImportUiEvent.OnFilePicked(uri?.toString()))
    }

    LaunchedEffect(online) { viewModel.onEvent(StatementImportUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(preselectAccountId) {
        if (preselectAccountId != null) viewModel.onEvent(StatementImportUiEvent.OnPreselectAccount(preselectAccountId))
    }
    StatementImportEffects(
        effects = viewModel.uiEffect,
        snackbarHostState = snackbarHostState,
        onLaunchPicker = { picker.launch(PICKER_MIME_TYPES) },
        onOpenPreview = onOpenPreview,
        onBackToPick = {},
        onOpenAccounts = onOpenAccounts,
        onExit = onExit,
        onOpenMapping = onOpenMapping
    )

    ImportPickContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onOpenManual = onOpenManual
    )
}

/** Xử lý hiệu ứng dùng chung cho bước chọn tệp và bước xem trước (cùng một ViewModel). */
@Composable
internal fun StatementImportEffects(
    effects: Flow<StatementImportUiEffect>,
    snackbarHostState: SnackbarHostState,
    onLaunchPicker: () -> Unit,
    onOpenPreview: () -> Unit,
    onBackToPick: () -> Unit,
    onOpenAccounts: () -> Unit,
    onExit: () -> Unit,
    onOpenResult: () -> Unit = {},
    onOpenTodo: () -> Unit = {},
    onOpenMapping: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        effects.collect { effect ->
            when (effect) {
                StatementImportUiEffect.LaunchFilePicker -> onLaunchPicker()
                StatementImportUiEffect.NavigateToPreview -> onOpenPreview()
                StatementImportUiEffect.NavigateBackToPick -> onBackToPick()
                StatementImportUiEffect.NavigateToAccounts -> onOpenAccounts()
                StatementImportUiEffect.ExitFlow -> onExit()
                StatementImportUiEffect.NavigateToResult -> onOpenResult()
                StatementImportUiEffect.NavigateToTodo -> onOpenTodo()
                StatementImportUiEffect.NavigateToMapping -> onOpenMapping()
                is StatementImportUiEffect.ShowMessage -> scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
            }
        }
    }
}

@Composable
fun ImportPickContent(
    state: StatementImportUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (StatementImportUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenManual: () -> Unit = {}
) {
    val showForm = state.permissionsLoaded && state.canUse && !state.planUnsupported
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.recon_imp_title),
                    onBack = onNavigateBack,
                    bottomPadding = 16.dp
                )
            }
        },
        bottomBar = { if (showForm) PickBottomBar(state, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ReconBanners(isReadOnly = state.isReadOnly, isOnline = state.isOnline)
            when {
                state.planUnsupported -> PlanUnsupportedContent(onBack = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) })
                !state.permissionsLoaded -> LoadingState()
                !state.canUse -> NoPermissionContent(onBack = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) })
                else -> Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    StepLabel(stringResource(R.string.recon_imp_step_pick, 1, state.totalSteps))
                    Text(
                        text = stringResource(R.string.recon_imp_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AccountSection(state = state, onEvent = onEvent)
                    FileSection(state = state, onEvent = onEvent)
                    // Lối vào S5 khi không có tệp. Thao tác ghi nên mờ khi chỉ đọc, mất mạng hoặc đang xem trước.
                    TextButton(
                        onClick = onOpenManual,
                        enabled = state.canUse && state.isOnline && !state.isReadOnly && !state.previewLoading && !state.committing,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("recon_import_manual_link")
                    ) { Text(stringResource(R.string.recon_imp_manual_link)) }
                }
            }
        }
    }
    StatementImportDialogs(state, onEvent)
}

@Composable
private fun PickBottomBar(state: StatementImportUiState, onEvent: (StatementImportUiEvent) -> Unit) {
    AppBottomActionBar {
        state.previewHint?.let { hint ->
            Text(
                text = stringResource(
                    when (hint) {
                        PreviewHint.ACCOUNT -> R.string.recon_imp_hint_account
                        PreviewHint.FILE -> R.string.recon_imp_hint_file
                        PreviewHint.OFFLINE -> R.string.recon_imp_hint_offline
                        PreviewHint.EXPIRED -> R.string.recon_imp_hint_expired
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppPrimaryButton(
            text = stringResource(R.string.recon_imp_btn_preview),
            enabled = state.canPreview,
            loading = state.previewLoading,
            onClick = { onEvent(StatementImportUiEvent.OnPreviewClicked) }
        )
    }
}

/** Hộp thoại dùng chung hai bước: hỏi thay tệp khi nhận tệp mới lúc bước xem trước đang mở (thiết kế mục 3.4). */
@Composable
internal fun StatementImportDialogs(state: StatementImportUiState, onEvent: (StatementImportUiEvent) -> Unit) {
    if (state.replacePrompt != null) {
        AppDialog(
            title = stringResource(R.string.recon_imp_replace_title),
            onDismiss = { onEvent(StatementImportUiEvent.OnReplaceShareDismissed) },
            dismissLabel = stringResource(R.string.recon_imp_replace_keep),
            confirmLabel = stringResource(R.string.recon_imp_replace_ok),
            onConfirm = { onEvent(StatementImportUiEvent.OnReplaceShareConfirmed) }
        ) {
            DialogMessage(stringResource(R.string.recon_imp_replace_message))
        }
    }
}

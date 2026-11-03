package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.SecureWindowEffect
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingAmountModeSelector
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingDateFormatChoice
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingFieldChoice
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingSaveSwitch
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingSheetHost
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingSkeleton
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingSummaryCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.MappingThousandSelector
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.NoPermissionContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PlanUnsupportedContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconBanners
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconErrorBlock
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.StepLabel

/**
 * M10-S1 bước 2: chọn cột sao kê (UC-M10-02, M10-R2). Hiện khi máy chủ trả 422 IMPORT_MAPPING_REQUIRED hoặc khi người dùng bấm
 * "Chọn lại cột". Chỉ hiện NHÃN cột máy chủ trả (không có giá trị ô nào của tệp). Dùng chung ViewModel với các bước khác.
 */
@Composable
fun ImportMappingScreen(
    viewModel: StatementImportViewModel,
    onNavigateBack: () -> Unit,
    onOpenPreview: () -> Unit,
    onBackToPick: () -> Unit,
    onExit: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }

    // Cùng chính sách với màn xem trước: chặn chụp màn hình trong luồng đối soát.
    SecureWindowEffect()
    LaunchedEffect(online) { viewModel.onEvent(StatementImportUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) { viewModel.onEvent(StatementImportUiEvent.OnMappingScreenOpened) }
    // Đang kiểm tra cột (xem trước, không ghi gì): Back ngắt lời gọi.
    BackHandler(enabled = state.mapping.submitting) { viewModel.onEvent(StatementImportUiEvent.OnMappingCancelSubmit) }
    StatementImportEffects(
        effects = viewModel.uiEffect,
        snackbarHostState = snackbarHostState,
        onLaunchPicker = {},
        onOpenPreview = onOpenPreview,
        onBackToPick = onBackToPick,
        onOpenAccounts = {},
        onExit = onExit
    )

    ImportMappingContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack
    )
}

@Composable
fun ImportMappingContent(
    state: StatementImportUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (StatementImportUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val draft = state.mapping.draft
    val showForm = state.permissionsLoaded && state.canUse && !state.planUnsupported &&
        draft != null && draft.headers.isNotEmpty()
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.recon_map_title),
                    onBack = {
                        if (state.mapping.submitting) onEvent(StatementImportUiEvent.OnMappingCancelSubmit) else onNavigateBack()
                    },
                    bottomPadding = 16.dp
                )
            }
        },
        bottomBar = { if (showForm) MappingBottomBar(state, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ReconBanners(isReadOnly = state.isReadOnly, isOnline = state.isOnline)
            when {
                state.planUnsupported -> PlanUnsupportedContent(onBack = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) })
                !state.permissionsLoaded -> LoadingState()
                !state.canUse -> NoPermissionContent(onBack = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) })
                draft == null -> LoadingState()
                // Rỗng: tệp không có hàng tiêu đề đọc được, nên không có cột nào để chọn.
                draft.headers.isEmpty() -> EmptyState(
                    icon = Icons.Default.ViewColumn,
                    title = stringResource(R.string.recon_map_empty_columns),
                    actionLabel = stringResource(R.string.recon_map_pick_other_file),
                    onAction = { onEvent(StatementImportUiEvent.OnBackToPickClicked) },
                    modifier = Modifier.weight(1f).testTag("recon_map_empty")
                )
                else -> MappingForm(state, draft, onEvent, Modifier.weight(1f))
            }
        }
    }
    val sheetDraft = state.mapping.draft
    if (sheetDraft != null && state.mapping.sheet != null) {
        MappingSheetHost(
            sheet = state.mapping.sheet,
            draft = sheetDraft,
            onColumnSelected = { field, label -> onEvent(StatementImportUiEvent.OnMappingColumnSelected(field, label)) },
            onDateFormatSelected = { onEvent(StatementImportUiEvent.OnMappingDateFormatSelected(it)) },
            onDismiss = { onEvent(StatementImportUiEvent.OnMappingSheetDismissed) }
        )
    }
    StatementImportDialogs(state, onEvent)
}

@Composable
private fun MappingForm(
    state: StatementImportUiState,
    draft: MappingDraft,
    onEvent: (StatementImportUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val editable = state.canEditMapping
    val optionalFields = listOf(
        StatementColumnField.BALANCE,
        StatementColumnField.SOURCE_ID,
        StatementColumnField.COUNTERPARTY_NAME,
        StatementColumnField.COUNTERPARTY_ACCOUNT
    )
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(16.dp).testTag("recon_map_form"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StepLabel(stringResource(R.string.recon_imp_step_map, 2, state.totalSteps))
        Text(
            text = stringResource(R.string.recon_map_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        MappingSummaryCard(
            accountName = state.selectedAccount?.name.orEmpty(),
            fileName = state.file?.displayName.orEmpty()
        )
        state.mapping.failure?.let { failure ->
            val rows = failure.badRowsText()
            val message = stringResource(ImportLabels.mappingFailureRes(failure)).let { if (rows.isEmpty()) it else it + "\n" + rows }
            ReconErrorBlock(message = message) {
                // Mất mạng và lỗi tạm thời: thử lại ngay bằng đúng lựa chọn hiện tại (cùng import_batch_id).
                if (failure.issue.isTransient) {
                    ReconOutlinedAction(
                        text = stringResource(R.string.recon_common_retry),
                        enabled = state.canSubmitMapping,
                        onClick = { onEvent(StatementImportUiEvent.OnMappingNextClicked) }
                    )
                }
            }
        }
        if (state.mapping.prefillLoading) {
            Text(
                text = stringResource(R.string.recon_map_loading_saved),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            MappingSkeleton()
        } else {
            MappingFields(state, draft, optionalFields, editable, onEvent)
        }
    }
}

@Composable
private fun MappingFields(
    state: StatementImportUiState,
    draft: MappingDraft,
    optionalFields: List<StatementColumnField>,
    editable: Boolean,
    onEvent: (StatementImportUiEvent) -> Unit
) {
    fun open(field: StatementColumnField) =
        onEvent(StatementImportUiEvent.OnMappingSheetOpened(MappingSheet.Column(field)))

    MappingFieldChoice(StatementColumnField.DATE, draft, editable, onClick = { open(StatementColumnField.DATE) })
    MappingDateFormatChoice(
        format = draft.dateFormat,
        enabled = editable,
        onClick = { onEvent(StatementImportUiEvent.OnMappingSheetOpened(MappingSheet.DateFormat)) }
    )
    MappingAmountModeSelector(
        selected = draft.amountMode,
        enabled = editable,
        onSelect = { onEvent(StatementImportUiEvent.OnMappingAmountModeSelected(it)) }
    )
    draft.amountMode.amountFields.forEach { field ->
        MappingFieldChoice(field, draft, editable, onClick = { open(field) })
    }
    MappingFieldChoice(StatementColumnField.CONTENT, draft, editable, onClick = { open(StatementColumnField.CONTENT) })
    optionalFields.forEach { field ->
        MappingFieldChoice(field, draft, editable, onClick = { open(field) })
    }
    MappingThousandSelector(
        selected = draft.thousandSeparator,
        enabled = editable,
        onSelect = { onEvent(StatementImportUiEvent.OnMappingThousandSelected(it)) }
    )
    MappingSaveSwitch(
        accountName = state.selectedAccount?.name.orEmpty(),
        checked = draft.saveForAccount,
        enabled = editable,
        onCheckedChange = { onEvent(StatementImportUiEvent.OnMappingSaveToggled(it)) }
    )
}

/** Thanh đáy: dòng gợi ý (lý do mờ đầu tiên) và nút "Tiếp tục" 56dp, có vòng xoay khi đang kiểm tra cột. */
@Composable
private fun MappingBottomBar(state: StatementImportUiState, onEvent: (StatementImportUiEvent) -> Unit) {
    AppBottomActionBar {
        if (state.mapping.submitting) {
            Text(
                text = stringResource(R.string.recon_map_checking),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            state.mappingHint?.let { hint ->
                Text(
                    text = stringResource(ImportLabels.mappingHintRes(hint)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AppPrimaryButton(
            text = stringResource(R.string.recon_map_btn_next),
            enabled = state.canSubmitMapping,
            loading = state.mapping.submitting,
            onClick = { onEvent(StatementImportUiEvent.OnMappingNextClicked) }
        )
    }
}

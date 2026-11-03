package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFileRules
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconInfoNote
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ResultCountsCard
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction
import com.pos.tax.reconciliation.ui.theme.successContent

/**
 * M10-S1 bước 4: kết quả sau khi ghi. Không có nút Back trên hero; Back hệ thống về tổng quan (không quay lại bước xem
 * trước để tránh bấm ghi lần hai). Bản sao tệp đã được xóa khi ghi xong.
 */
@Composable
fun ImportResultScreen(
    viewModel: StatementImportViewModel,
    onOpenTodo: () -> Unit,
    onExit: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.onEvent(StatementImportUiEvent.OnResultScreenOpened) }
    BackHandler { viewModel.onEvent(StatementImportUiEvent.OnLeaveFlowClicked) }
    StatementImportEffects(
        effects = viewModel.uiEffect,
        snackbarHostState = snackbarHostState,
        onLaunchPicker = {},
        onOpenPreview = {},
        onBackToPick = {},
        onOpenAccounts = {},
        onExit = onExit,
        onOpenTodo = onOpenTodo
    )
    ImportResultContent(
        result = state.result,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent
    )
}

@Composable
fun ImportResultContent(
    result: ImportResultSummary?,
    snackbarHostState: SnackbarHostState,
    onEvent: (StatementImportUiEvent) -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(title = stringResource(R.string.recon_res_title), onBack = null, bottomPadding = 16.dp)
            }
        },
        bottomBar = { if (result != null) ResultBottomBar(result, onEvent) }
    ) { padding ->
        if (result != null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ResultHeader()
                if (result.replayed) ReconInfoNote(stringResource(R.string.recon_res_replayed))
                AccountPeriodCard(result)
                ResultCountsCard(
                    title = stringResource(R.string.recon_res_counts_title),
                    counts = result.counts,
                    footer = stringResource(
                        R.string.recon_res_summary,
                        ImportLabels.formatCount(result.newRows),
                        ImportLabels.formatCount(result.duplicateRows),
                        ImportLabels.formatCount(result.invalidRows)
                    )
                )
                Text(
                    text = stringResource(R.string.recon_res_untouched),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Biểu tượng dấu tích lớn kèm chữ (không chỉ dựa vào màu). */
@Composable
private fun ResultHeader() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = successContent(),
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = stringResource(R.string.recon_res_done),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AccountPeriodCard(result: ImportResultSummary) {
    AppSurfaceCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = result.accountName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            val context = androidx.compose.ui.platform.LocalContext.current
            AccountLabelFormat.secondary(
                name = result.accountName,
                bankName = result.bankName,
                last4 = result.last4,
                bankTemplate = context.getString(R.string.recon_common_account_masked),
                last4Template = context.getString(R.string.recon_common_account_last4)
            )?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val from = StatementFileRules.formatIsoDate(result.dateFromIso)
            val to = StatementFileRules.formatIsoDate(result.dateToIso)
            if (from != null && to != null) {
                Text(
                    text = stringResource(R.string.recon_prev_range, from, to),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Có việc cần xử lý: "Xem việc cần xử lý (n)" là nút chính, "Về tổng quan" là nút phụ. Không có: chỉ "Về tổng quan". */
@Composable
private fun ResultBottomBar(result: ImportResultSummary, onEvent: (StatementImportUiEvent) -> Unit) {
    AppBottomActionBar {
        if (result.needAction > 0) {
            AppPrimaryButton(
                text = stringResource(R.string.recon_res_btn_todo, result.needAction),
                onClick = { onEvent(StatementImportUiEvent.OnResultTodoClicked) }
            )
            ReconOutlinedAction(
                text = stringResource(R.string.recon_res_btn_hub),
                onClick = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            AppPrimaryButton(
                text = stringResource(R.string.recon_res_btn_hub),
                onClick = { onEvent(StatementImportUiEvent.OnLeaveFlowClicked) }
            )
        }
    }
}

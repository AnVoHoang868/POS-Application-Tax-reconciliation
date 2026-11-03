@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.DashedDivider
import com.pos.tax.reconciliation.ui.common.DetailRow
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFormat
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconInfoNote
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconResultChip
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.SecureWindowEffect
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.NoPermissionContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PlanUnsupportedContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconBanners
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction
import com.pos.tax.reconciliation.ui.theme.successContent
import kotlinx.coroutines.delay

/**
 * M10-S5 nhập tay một giao dịch ngân hàng. Cửa sổ đặt FLAG_SECURE (có nội dung chuyển khoản, tên và tài khoản đối tác).
 * Thành công thì màn kết quả thay biểu mẫu tại chỗ (không có Back về biểu mẫu để tránh lưu hai lần).
 */
@Composable
fun ManualScreen(
    onNavigateBack: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenDetail: (String) -> Unit,
    viewModel: ManualViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val focus = remember { ManualFocus() }

    SecureWindowEffect()
    LaunchedEffect(online) { viewModel.onEvent(ManualUiEvent.OnConnectivityChanged(online)) }
    // Tiêu điểm tự đặt vào ô Số tiền khi mở màn.
    LaunchedEffect(Unit) {
        delay(300)
        runCatching { focus.amount.requestFocus() }
    }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                ManualUiEffect.Close -> onNavigateBack()
                ManualUiEffect.NavigateToAccounts -> onOpenAccounts()
                is ManualUiEffect.NavigateToDetail -> onOpenDetail(effect.reconciliationId)
                is ManualUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is ManualUiEffect.FocusField -> runCatching {
                    when (effect.field) {
                        ManualField.AMOUNT -> focus.amount.requestFocus()
                        ManualField.ACCOUNT -> focus.account.bringIntoView()
                        ManualField.TIME -> focus.time.bringIntoView()
                        ManualField.DESCRIPTION -> focus.description.requestFocus()
                        ManualField.SOURCE_ID -> focus.sourceId.requestFocus()
                        ManualField.COUNTERPARTY_NAME -> focus.counterpartyName.requestFocus()
                        ManualField.COUNTERPARTY_ACCOUNT -> focus.counterpartyAccount.requestFocus()
                    }
                }
            }
        }
    }
    BackHandler(enabled = true) { viewModel.onEvent(ManualUiEvent.OnBackPressed) }

    ManualContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = { viewModel.onEvent(ManualUiEvent.OnBackPressed) },
        focus = focus
    )
}

@Composable
fun ManualContent(
    state: ManualUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (ManualUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    focus: ManualFocus = ManualFocus()
) {
    val showForm = state.permissionsLoaded && state.canUse && !state.planUnsupported
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(title = stringResource(R.string.recon_man_title), onBack = onNavigateBack, bottomPadding = 16.dp)
            }
        },
        bottomBar = { if (showForm && state.result == null) ManualBottomBar(state, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ReconBanners(isReadOnly = state.isReadOnly, isOnline = state.isOnline)
            when {
                state.planUnsupported -> PlanUnsupportedContent(onBack = { onEvent(ManualUiEvent.OnGoHubClicked) })
                !state.permissionsLoaded -> LoadingState()
                !state.canUse -> NoPermissionContent(onBack = { onEvent(ManualUiEvent.OnGoHubClicked) })
                state.result != null -> ManualResultContent(state.result, onEvent, Modifier.weight(1f))
                else -> ManualForm(state, focus, onEvent, Modifier.weight(1f))
            }
        }
    }
    ManualSheets(state, onEvent)
    ManualDialogs(state, onEvent)
}

@Composable
private fun ManualForm(state: ManualUiState, focus: ManualFocus, onEvent: (ManualUiEvent) -> Unit, modifier: Modifier) {
    val enabled = !state.inputsLocked && !state.isSubmitting
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp).testTag("recon_manual_form")
    ) {
        ManualIssueBlock(state, onEvent)
        Text(
            text = stringResource(R.string.recon_man_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TypeField(state, enabled, onEvent)
        AmountField(state, enabled, focus, onEvent)
        AccountField(state, enabled, focus, onEvent)
        TimeField(state, enabled, focus, onEvent)
        TextFields(state, enabled, focus, onEvent)
    }
}

/** Thanh đáy: dòng gợi ý việc còn thiếu (ẩn khi đủ điều kiện) và nút "Lưu giao dịch" 56dp; đang gửi: "Đang lưu…". */
@Composable
private fun ManualBottomBar(state: ManualUiState, onEvent: (ManualUiEvent) -> Unit) {
    AppBottomActionBar(Modifier.imePadding()) {
        val hint = state.hint
        if (hint != null && !state.isSubmitting && !state.inputsLocked) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(hintRes(hint)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AppPrimaryButton(
            text = stringResource(if (state.isSubmitting) R.string.recon_man_saving else R.string.recon_man_btn_save),
            onClick = { onEvent(ManualUiEvent.OnSubmitClicked) },
            enabled = state.canSubmit || state.isSubmitting,
            loading = state.isSubmitting
        )
    }
}

@Composable
private fun ManualDialogs(state: ManualUiState, onEvent: (ManualUiEvent) -> Unit) {
    if (state.showConfirm) {
        // Hộp xác nhận bắt buộc trước khi ghi. Đang gửi thì khóa, không đóng được.
        AppDialog(
            title = stringResource(R.string.recon_man_confirm_title),
            onDismiss = { onEvent(ManualUiEvent.OnConfirmDismiss) },
            confirmLabel = stringResource(R.string.recon_man_confirm_ok),
            onConfirm = { onEvent(ManualUiEvent.OnConfirmSubmit) },
            dismissLabel = stringResource(R.string.recon_man_confirm_back),
            loading = state.isSubmitting,
            icon = Icons.Default.Info,
            centered = true
        ) {
            ConfirmSummary(state)
        }
    }
    if (state.showDiscard) {
        AppDialog(
            title = stringResource(R.string.recon_man_discard_title),
            onDismiss = { onEvent(ManualUiEvent.OnDiscardDismiss) },
            confirmLabel = stringResource(R.string.recon_man_discard_ok),
            onConfirm = { onEvent(ManualUiEvent.OnDiscardConfirm) },
            dismissLabel = stringResource(R.string.recon_man_discard_keep),
            icon = Icons.Default.Warning,
            destructive = true
        ) {
            Text(stringResource(R.string.recon_man_discard_message), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Tóm tắt kiểu biên lai: số tiền lớn có dấu và nhãn loại, rồi tài khoản, thời điểm, nội dung, mã giao dịch. */
@Composable
private fun ConfirmSummary(state: ManualUiState) {
    val amount = state.amount ?: 0L
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        DashedDivider()
        Text(
            text = (if (state.isCredit) "+" else "-") + ReconFormat.money(amount),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(if (state.isCredit) R.string.recon_man_type_credit else R.string.recon_man_type_debit),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        DashedDivider()
        state.selectedAccount?.let { account ->
            DetailRow(
                stringResource(R.string.recon_man_confirm_account),
                com.pos.tax.reconciliation.ui.feature.reconciliation.statement.AccountLabelFormat.label(
                    account.name,
                    account.last4,
                    LocalContext.current.getString(R.string.recon_common_account_masked)
                )
            )
        }
        DetailRow(
            stringResource(R.string.recon_man_confirm_time),
            state.timeMillis?.let { VnTime.formatDateTimeMillis(it) } ?: stringResource(R.string.recon_man_time_now)
        )
        if (state.description.isNotBlank()) {
            DetailRow(stringResource(R.string.recon_man_confirm_desc), state.description.trim())
        }
        if (state.sourceId.isNotEmpty()) {
            DetailRow(stringResource(R.string.recon_man_confirm_srcid), state.sourceId)
        }
        Text(
            text = stringResource(if (state.isCredit) R.string.recon_man_confirm_note_credit else R.string.recon_man_confirm_note_debit),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Màn kết quả tại chỗ: dấu tích, số tiền, chip kết quả khớp do máy chủ trả, ghi chú bước tiếp theo. Cần xử lý thì nút chính
 * "Xử lý ngay" tới S3; luôn có "Nhập tiếp" (biểu mẫu mới, id mới) và "Về tổng quan". Không hiển thị số tài khoản đối tác.
 */
@Composable
private fun ManualResultContent(result: ManualResultState, onEvent: (ManualUiEvent) -> Unit, modifier: Modifier) {
    val txn = result.result
    val recon = txn.reconciliation
    val isCredit = txn.type == ManualTxnType.CREDIT
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp).testTag("recon_manual_result")
    ) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = successContent(),
            modifier = Modifier.size(56.dp)
        )
        Text(
            text = stringResource(R.string.recon_man_done_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        if (txn.replayed) {
            Text(
                text = stringResource(R.string.recon_man_done_replayed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Text(
            text = (if (isCredit) "+" else "-") + ReconFormat.money(txn.amount),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        if (txn.accountName.isNotBlank()) {
            Text(
                text = txn.accountName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        val whenText = ReconFormat.dateTime(txn.transactionTimeIso)
        if (whenText.isNotEmpty()) {
            Text(whenText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            !isCredit -> AppStatusChip(text = stringResource(R.string.recon_man_result_debit), tone = ChipTone.Neutral)
            recon != null -> ReconResultChip(recon.result)
        }
        resultNote(result)?.let { ReconInfoNote(stringResource(it.first, *it.second.toTypedArray())) }

        val needsAction = recon?.needsAction == true
        if (needsAction) {
            AppPrimaryButton(
                text = stringResource(R.string.recon_man_done_resolve),
                onClick = { onEvent(ManualUiEvent.OnResultResolve) }
            )
            ReconOutlinedAction(
                text = stringResource(R.string.recon_man_done_again),
                onClick = { onEvent(ManualUiEvent.OnResultAgain) },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(onClick = { onEvent(ManualUiEvent.OnGoHubClicked) }, modifier = Modifier.fillMaxWidth().padding(top = 0.dp)) {
                Text(stringResource(R.string.recon_man_done_hub))
            }
        } else {
            AppPrimaryButton(
                text = stringResource(R.string.recon_man_done_hub),
                onClick = { onEvent(ManualUiEvent.OnGoHubClicked) }
            )
            ReconOutlinedAction(
                text = stringResource(R.string.recon_man_done_again),
                onClick = { onEvent(ManualUiEvent.OnResultAgain) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Ghi chú theo kết quả: (id chuỗi, tham số). Null khi không cần ghi chú. */
internal fun resultNote(result: ManualResultState): Pair<Int, List<Any>>? {
    val txn = result.result
    val recon = txn.reconciliation
    return when {
        txn.type == ManualTxnType.DEBIT -> R.string.recon_man_debit_note to emptyList()
        recon == null -> null
        recon.result == ReconResult.MATCHED || recon.result == ReconResult.MANUAL_CONFIRMED ->
            result.invoiceCode?.let { R.string.recon_man_done_invoice to listOf<Any>(it) }
        recon.result == ReconResult.UNMATCHED -> R.string.recon_man_done_unmatched_note to emptyList()
        recon.result == ReconResult.UNDERPAID || recon.result == ReconResult.OVERPAID ->
            R.string.recon_man_done_diff_note to emptyList()
        else -> null
    }
}

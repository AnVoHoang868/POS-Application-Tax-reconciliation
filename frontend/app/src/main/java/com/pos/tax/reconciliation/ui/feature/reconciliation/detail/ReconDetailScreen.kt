package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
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
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFailure
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFormat
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconInfoNote
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconLabels
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPrimaryAction
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.SecureWindowEffect
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.NoPermissionContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PlanUnsupportedContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconBanners
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconErrorBlock
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import kotlinx.coroutines.delay

/**
 * M10-S3 chi tiết một giao dịch và xử lý sai lệch. Có tên đối tác và nội dung chuyển khoản nên màn chặn chụp màn hình
 * (FLAG_SECURE, đã chốt).
 */
@Composable
fun ReconDetailScreen(
    onNavigateBack: () -> Unit,
    onOpenInvoice: (String) -> Unit,
    onCreateCategory: () -> Unit,
    createdCategoryId: String?,
    onCreatedCategoryConsumed: () -> Unit,
    viewModel: ReconDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val noteFocus = remember { FocusRequester() }
    val context = LocalContext.current

    SecureWindowEffect()
    BackHandler { viewModel.onEvent(ReconDetailUiEvent.OnBackClicked) }
    LaunchedEffect(online) { viewModel.onEvent(ReconDetailUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(createdCategoryId) {
        if (createdCategoryId != null) {
            viewModel.onEvent(ReconDetailUiEvent.OnCategoryCreated(createdCategoryId))
            onCreatedCategoryConsumed()
        }
    }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ReconDetailUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                ReconDetailUiEffect.NavigateBack -> onNavigateBack()
                is ReconDetailUiEffect.OpenInvoice -> onOpenInvoice(effect.invoiceId)
                ReconDetailUiEffect.OpenCreateCategory -> onCreateCategory()
                ReconDetailUiEffect.FocusNote -> {
                    delay(150) // chờ ô lý do được dựng xong rồi mới đặt tiêu điểm
                    runCatching { noteFocus.requestFocus() }
                }
            }
        }
    }
    ReconDetailContent(state, snackbarHostState, noteFocus, viewModel::onEvent)
}

@Composable
fun ReconDetailContent(
    state: ReconDetailUiState,
    snackbarHostState: SnackbarHostState,
    noteFocus: FocusRequester,
    onEvent: (ReconDetailUiEvent) -> Unit
) {
    val showBar = state.load == DetailLoad.LOADED && state.canUse && !state.planUnsupported &&
        state.actions.isNotEmpty() && !state.unknownOutcome
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.recon_det_title),
                    onBack = { onEvent(ReconDetailUiEvent.OnBackClicked) },
                    bottomPadding = 16.dp
                )
            }
        },
        bottomBar = { if (showBar) ResolveBar(state, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ReconBanners(isReadOnly = state.isReadOnly, isOnline = state.isOnline)
            val back = { onEvent(ReconDetailUiEvent.OnBackClicked) }
            when {
                state.planUnsupported -> PlanUnsupportedContent(onBack = back)
                !state.permissionsLoaded -> LoadingState()
                !state.canUse -> NoPermissionContent(onBack = back)
                state.load == DetailLoad.LOADING -> LoadingState(Modifier.testTag("recon_loading"))
                state.load == DetailLoad.NOT_FOUND -> NotFoundContent(onBack = back)
                state.load == DetailLoad.ERROR -> Column(Modifier.padding(16.dp)) {
                    ReconErrorBlock(
                        message = stringResource(
                            if (state.loadIssue == ReconIssue.NETWORK) R.string.recon_err_network else R.string.recon_common_load_error
                        )
                    ) {
                        ReconOutlinedAction(
                            text = stringResource(R.string.recon_common_retry),
                            onClick = { onEvent(ReconDetailUiEvent.OnRetry) }
                        )
                    }
                }
                else -> state.detail?.let { DetailBody(state, it, noteFocus, onEvent, Modifier.weight(1f)) }
            }
        }
    }
    DetailDialogs(state, onEvent)
    if (state.categorySheetOpen) CategorySheet(state, onEvent)
}

@Composable
private fun NotFoundContent(onBack: () -> Unit) {
    Column(
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(32.dp)
    ) {
        Text(
            text = stringResource(R.string.recon_det_not_found),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        ReconPrimaryAction(text = stringResource(R.string.recon_det_back_to_list), onClick = onBack)
    }
}

@Composable
private fun DetailBody(
    state: ReconDetailUiState,
    detail: ReconDetail,
    noteFocus: FocusRequester,
    onEvent: (ReconDetailUiEvent) -> Unit,
    modifier: Modifier
) {
    val inputsEnabled = !state.submitting && state.canUse && !state.isReadOnly && state.isOnline
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        state.blockFailure?.let { BlockFailure(it) }
        if (state.unknownOutcome) {
            ReconErrorBlock(message = stringResource(R.string.recon_det_net_error)) {
                RecheckButton(rechecking = state.rechecking, onClick = { onEvent(ReconDetailUiEvent.OnRecheck) })
            }
        }
        TransactionCard(detail)
        ResultCard(detail, onOpenInvoice = { onEvent(ReconDetailUiEvent.OnOpenInvoice(it)) })
        when {
            state.isHandled -> ResolvedCard(detail)
            detail.result == ReconResult.MATCHED || detail.result == ReconResult.MANUAL_CONFIRMED -> Unit
            else -> ActionArea(state, detail, noteFocus, inputsEnabled, onEvent)
        }
    }
}

/** Lỗi chặn đầu màn: chuỗi riêng theo mã (không dùng thông báo của máy chủ). AMOUNT_MISMATCH kèm hai số tiền máy chủ trả. */
@Composable
private fun BlockFailure(failure: ReconFailure) {
    val message = if (failure.issue == ReconIssue.AMOUNT_MISMATCH && failure.expected != null && failure.actual != null) {
        stringResource(R.string.recon_err_amount_mismatch, ReconFormat.money(failure.actual), ReconFormat.money(failure.expected))
    } else stringResource(ReconLabels.issueRes(failure.issue))
    ReconErrorBlock(message = message)
}

/** Gợi ý khớp (khi được phép), chọn hành động, vùng nhập theo hành động và ô lý do. */
@Composable
private fun ActionArea(
    state: ReconDetailUiState,
    detail: ReconDetail,
    noteFocus: FocusRequester,
    inputsEnabled: Boolean,
    onEvent: (ReconDetailUiEvent) -> Unit
) {
    if (ResolveAction.MATCH_TO_PAYMENT in state.actions) {
        SuggestionsSection(
            suggestions = detail.suggestions,
            selectedId = state.selectedPaymentId,
            enabled = inputsEnabled,
            issue = state.suggestionIssue,
            onSelect = {
                // Chọn gợi ý đồng thời chọn hành động khớp tay (gợi ý chỉ có nghĩa với hành động này).
                if (state.selectedAction != ResolveAction.MATCH_TO_PAYMENT) onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
                onEvent(ReconDetailUiEvent.OnSuggestionSelected(it))
            }
        )
    }
    if (state.actions.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.recon_det_action_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            state.actions.forEach { action ->
                ActionChoice(
                    action = action,
                    selected = state.selectedAction == action,
                    enabled = inputsEnabled,
                    onSelect = { onEvent(ReconDetailUiEvent.OnActionSelected(action)) }
                )
            }
        }
    }
    if (state.collectUnavailable) ReconInfoNote(stringResource(R.string.recon_det_collect_unavailable))
    if (state.selectedAction != null) {
        ActionInfo(state)
        state.amountMismatch?.let { (transferred, expected) -> AmountMismatchWarning(transferred, expected) }
        if (state.selectedAction == ResolveAction.RECORD_OTHER_INCOME) {
            CategoryField(state, enabled = inputsEnabled, onClick = { onEvent(ReconDetailUiEvent.OnCategoryFieldClicked) })
        }
        NoteField(
            state = state,
            enabled = inputsEnabled,
            focusRequester = noteFocus,
            onChange = { onEvent(ReconDetailUiEvent.OnNoteChanged(it)) },
            onFocusLost = { onEvent(ReconDetailUiEvent.OnNoteFocusLost) }
        )
    }
}

/** Thanh đáy: dòng gợi ý nêu lý do nút mờ đầu tiên + nút "Xử lý giao dịch" (nút chính, không đỏ). */
@Composable
private fun ResolveBar(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    AppBottomActionBar {
        state.resolveHint?.let {
            Text(
                text = stringResource(resolveHintRes(it)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppPrimaryButton(
            text = stringResource(R.string.recon_det_btn_resolve),
            enabled = state.canResolve,
            loading = state.submitting,
            onClick = { onEvent(ReconDetailUiEvent.OnResolveClicked) }
        )
    }
}

@androidx.annotation.StringRes
internal fun resolveHintRes(hint: ResolveHint): Int = when (hint) {
    ResolveHint.ACTION -> R.string.recon_det_hint_action
    ResolveHint.SUGGESTION -> R.string.recon_det_hint_suggestion
    ResolveHint.CATEGORY -> R.string.recon_det_hint_category
    ResolveHint.NOTE -> R.string.recon_det_hint_note
    ResolveHint.OFFLINE -> R.string.recon_imp_hint_offline
    ResolveHint.EXPIRED -> R.string.recon_imp_hint_expired
}

@Composable
private fun DetailDialogs(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    if (state.confirmOpen) ConfirmDialog(state, onEvent)
    if (state.discardPromptOpen) {
        AppDialog(
            title = stringResource(R.string.recon_common_discard_title),
            onDismiss = { onEvent(ReconDetailUiEvent.OnDiscardDismissed) },
            dismissLabel = stringResource(R.string.recon_common_discard_keep),
            confirmLabel = stringResource(R.string.recon_common_discard_ok),
            onConfirm = { onEvent(ReconDetailUiEvent.OnDiscardConfirmed) }
        ) {
            DialogMessage(stringResource(R.string.recon_common_discard_message))
        }
    }
}

/**
 * Hộp xác nhận bắt buộc cho mọi hành động: số tiền, đối tác, hành động, đối tượng liên quan, lý do (cắt 2 dòng) và cảnh
 * báo "Không thể xử lý lại". Hai nút 48dp, "Quay lại" là nút an toàn bên trái; không dùng đỏ.
 */
@Composable
private fun ConfirmDialog(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    val detail = state.detail ?: return
    val action = state.selectedAction ?: return
    AppDialog(
        title = stringResource(R.string.recon_det_confirm_title),
        onDismiss = { onEvent(ReconDetailUiEvent.OnConfirmDismissed) },
        dismissLabel = stringResource(R.string.recon_det_confirm_back),
        confirmLabel = stringResource(R.string.recon_det_confirm_ok),
        onConfirm = { onEvent(ReconDetailUiEvent.OnConfirmed) },
        loading = state.submitting
    ) {
        Text(
            text = ReconFormat.signedMoney(detail.txn.brief.amount),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        detail.txn.brief.counterpartyName?.let { ConfirmLine(stringResource(R.string.recon_det_counterparty), it) }
        ConfirmLine(stringResource(R.string.recon_det_action_title), stringResource(ReconLabels.actionRes(action)))
        when (action) {
            ResolveAction.MATCH_TO_PAYMENT -> state.selectedSuggestion?.let {
                ConfirmLine(stringResource(R.string.recon_det_invoice), it.invoiceCode)
            }
            ResolveAction.RECORD_OTHER_INCOME -> state.selectedCategory?.let {
                ConfirmLine(stringResource(R.string.recon_det_category_label), it.name)
            }
            else -> Unit
        }
        ConfirmLine(stringResource(R.string.recon_det_note_label), NoteRules.normalized(state.note), maxLines = 2)
        DialogMessage(stringResource(R.string.recon_det_confirm_once))
        val actionNote = when (action) {
            ResolveAction.MATCH_TO_PAYMENT -> R.string.recon_det_confirm_match
            ResolveAction.RECORD_OTHER_INCOME -> R.string.recon_det_confirm_income
            ResolveAction.COLLECT_REMAINDER -> R.string.recon_det_confirm_collect
            ResolveAction.REFUND_CUSTOMER, ResolveAction.IGNORE -> R.string.recon_det_confirm_no_book
        }
        if (action == ResolveAction.COLLECT_REMAINDER) {
            androidx.compose.material3.Surface(
                color = SemanticWarning.copy(alpha = 0.18f),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(actionNote), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp)) }
        } else {
            DialogMessage(stringResource(actionNote))
        }
        if (state.submitting) CircularProgressIndicator(Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ConfirmLine(label: String, value: String, maxLines: Int = Int.MAX_VALUE) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = maxLines,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

/** Bảng đáy chọn danh mục thu khác: tải, lỗi (thử lại), rỗng (kèm "Tạo danh mục" khi có quyền), hoặc danh sách. */
@Composable
private fun CategorySheet(state: ReconDetailUiState, onEvent: (ReconDetailUiEvent) -> Unit) {
    CashbookSheet(
        title = stringResource(R.string.recon_det_category_label),
        onDismiss = { onEvent(ReconDetailUiEvent.OnDismissCategorySheet) }
    ) {
        when {
            state.categoriesLoad == CategoriesLoad.LOADING || state.categoriesLoad == CategoriesLoad.IDLE ->
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                }
            state.categoriesLoad == CategoriesLoad.ERROR -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.recon_common_load_error), style = MaterialTheme.typography.bodyMedium)
                ReconOutlinedAction(stringResource(R.string.recon_common_retry), onClick = { onEvent(ReconDetailUiEvent.OnRetryCategories) })
            }
            state.categories.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.recon_det_category_empty), style = MaterialTheme.typography.bodyMedium)
                if (state.canCreateCategory) {
                    ReconPrimaryAction(
                        text = stringResource(R.string.recon_det_category_create),
                        onClick = { onEvent(ReconDetailUiEvent.OnCreateCategoryClicked) },
                        enabled = state.isOnline && !state.isReadOnly
                    )
                }
            }
            else -> state.categories.forEach { option ->
                SheetOptionRow(
                    text = option.name,
                    selected = option.id == state.selectedCategoryId,
                    onClick = { onEvent(ReconDetailUiEvent.OnCategorySelected(option.id)) }
                )
            }
        }
    }
}

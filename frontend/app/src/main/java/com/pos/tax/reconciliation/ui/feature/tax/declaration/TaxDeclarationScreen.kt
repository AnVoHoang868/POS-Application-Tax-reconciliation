package com.pos.tax.reconciliation.ui.feature.tax.declaration

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.share.ReceiptFile
import com.pos.tax.reconciliation.core.share.shareChooser
import com.pos.tax.reconciliation.core.share.shareChooserMulti
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxDetailSkeleton
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.components.scopeMessageRes
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.DeclarationBanners
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.DeclarationDialogs
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.DeclarationInputsCard
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.DeclarationLinesSection
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.DeclarationMeta
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.DeclarationStatusStrip
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.DeclarationSummaryCard
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.DeclarationWarnings
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.ExportBlock
import com.pos.tax.reconciliation.ui.feature.tax.declaration.components.ProvisionalNote
import com.pos.tax.reconciliation.ui.feature.tax.declarations.DeclarationNotice
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M11-S4: chi tiết tờ khai (xem thử, nháp, đã chốt, đã nộp). Thu state, bắt effect, điều hướng. */
@Composable
fun TaxDeclarationScreen(
    onNavigateBack: () -> Unit,
    onReplaceWith: (String, DeclarationNotice?) -> Unit,
    onOpenProfile: (Int) -> Unit,
    viewModel: TaxDeclarationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxDeclarationUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxDeclarationUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val text = effect.intArg?.let { context.getString(effect.messageRes, it) } ?: context.getString(effect.messageRes)
                    snackbarHostState.showSnackbar(text)
                }
                TaxDeclarationUiEffect.ExportRateLimited -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = context.getString(R.string.m11_exp_err_rate),
                        actionLabel = context.getString(R.string.m11_retry)
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.onEvent(TaxDeclarationUiEvent.OnExport)
                }
                is TaxDeclarationUiEffect.ShareFile -> context.startActivity(
                    shareChooser(ReceiptFile(Uri.parse(effect.file.uriString), effect.file.mime), context.getString(R.string.m11_exp_share_title))
                )
                is TaxDeclarationUiEffect.ShareFiles -> context.startActivity(
                    shareChooserMulti(
                        effect.files.map { ReceiptFile(Uri.parse(it.uriString), it.mime) },
                        context.getString(R.string.m11_exp_share_title)
                    )
                )
                TaxDeclarationUiEffect.NavigateBack -> onNavigateBack()
                is TaxDeclarationUiEffect.OpenLink -> runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(effect.url)))
                }.onFailure { snackbarHostState.showSnackbar(context.getString(R.string.m11_guide_open_failed)) }
                is TaxDeclarationUiEffect.ReplaceWithDeclaration -> onReplaceWith(effect.id, effect.notice)
                is TaxDeclarationUiEffect.NavigateToProfile -> onOpenProfile(effect.year)
            }
        }
    }

    TaxDeclarationContent(uiState, snackbarHostState, viewModel::onEvent)
}

@Composable
fun TaxDeclarationContent(
    uiState: TaxDeclarationUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxDeclarationUiEvent) -> Unit
) {
    val d = uiState.declaration
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = { DeclarationHero(uiState, d, onEvent) },
        bottomBar = { if (d != null && uiState.canManage && !uiState.noPermission) DeclarationBottomBar(uiState, d, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.noPermission) {
                TaxNoPermission()
                return@Column
            }
            TaxBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            Box(Modifier.weight(1f).fillMaxWidth()) { DeclarationBody(uiState, d, onEvent) }
        }
    }
    if (d != null) DeclarationDialogs(uiState, d, onEvent)
}

/** Hero: Back, tiêu đề theo kỳ, mẫu; chip trạng thái và "Bổ sung lần N". */
@Composable
private fun DeclarationHero(uiState: TaxDeclarationUiState, d: TaxDeclaration?, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    val spec = (uiState.source as? DeclarationSource.Preview)?.spec
    val type = d?.periodType ?: spec?.periodType
    val title = when (type) {
        TaxPeriodType.QUARTER -> stringResource(R.string.m11_decl_title_quarter, d?.item?.periodNo ?: spec?.periodNo ?: 0, d?.item?.taxYear ?: spec?.taxYear ?: 0)
        TaxPeriodType.ANNUAL_NOTICE -> stringResource(R.string.m11_decl_title_notice, d?.item?.taxYear ?: spec?.taxYear ?: 0)
        TaxPeriodType.ANNUAL_SETTLEMENT -> stringResource(R.string.m11_decl_title_settlement, d?.item?.taxYear ?: spec?.taxYear ?: 0)
        null -> stringResource(R.string.m11_decl_error_title)
    }
    AppHero {
        AppHeroTopBar(title = title, subtitle = d?.item?.formCode?.takeIf { it.isNotBlank() }, onBack = { onEvent(TaxDeclarationUiEvent.OnBack) })
    }
}

/** Bốn trạng thái: tải, không tìm thấy / không áp dụng (rỗng), lỗi chặn, dữ liệu. */
@Composable
private fun DeclarationBody(uiState: TaxDeclarationUiState, d: TaxDeclaration?, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    when {
        d != null -> DeclarationContent(uiState, d, onEvent)
        uiState.notFound -> ArtEmptyState(
            art = { com.pos.tax.reconciliation.ui.common.EmptyArt(Icons.Default.SearchOff, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m11_decl_not_found_title),
            modifier = Modifier.fillMaxSize().testTag("tax_decl_not_found"),
            primary = { AppPrimaryButton(stringResource(R.string.m11_decl_back_to_list), { onEvent(TaxDeclarationUiEvent.OnBack) }) }
        )
        uiState.previewError != null -> PreviewErrorState(uiState.previewError, onEvent)
        uiState.loadError != null -> TaxLoadErrorState(
            error = uiState.loadError,
            title = stringResource(if (uiState.isPreview) R.string.m11_decl_preview_load_error else R.string.m11_decl_error_title),
            onRetry = { onEvent(TaxDeclarationUiEvent.OnRetry) }
        )
        else -> TaxDetailSkeleton(Modifier.testTag("tax_decl_loading"))
    }
}

/** Xem thử bị từ chối (thiếu hồ sơ hoặc không áp dụng): nói rõ lý do và đường đi tiếp. */
@Composable
private fun PreviewErrorState(error: PreviewError, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    val (message, actionRes, action) = when (error) {
        is PreviewError.NotApplicable -> Triple(stringResource(error.messageRes), R.string.m11_decl_back_to_list, TaxDeclarationUiEvent.OnBack)
        is PreviewError.ProfileRequired -> Triple(stringResource(R.string.m11_new_err_profile, error.year), R.string.m11_new_open_profile, TaxDeclarationUiEvent.OnOpenProfile)
        is PreviewError.OutOfScope -> Triple(
            stringResource(if (error.reason == null) R.string.m11_new_err_scope_out else scopeMessageRes(error.reason)),
            R.string.m11_ov_open_profile, TaxDeclarationUiEvent.OnOpenProfile
        )
        PreviewError.ProfitUnsupported -> Triple(stringResource(R.string.m11_new_err_profit_unsupported), R.string.m11_ov_open_profile, TaxDeclarationUiEvent.OnOpenProfile)
    }
    ArtEmptyState(
        art = { com.pos.tax.reconciliation.ui.common.EmptyArt(Icons.Default.Description, CashflowKind.Neutral, badges = false) },
        title = message,
        modifier = Modifier.fillMaxSize().testTag("tax_decl_preview_error"),
        primary = { AppPrimaryButton(stringResource(actionRes), { onEvent(action) }) }
    )
}

@Composable
private fun DeclarationContent(uiState: TaxDeclarationUiState, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    val focus = remember { FocusRequester() }
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PosSpacing.l).testTag("tax_decl_content")
    ) {
        DeclarationStatusStrip(d, uiState.today)
        DeclarationBanners(uiState, d)
        DeclarationSummaryCard(d, uiState.today)
        DeclarationWarnings(d)
        DeclarationLinesSection(d)
        if (uiState.showInputs) DeclarationInputsCard(uiState, d, focus, onEvent)
        ProvisionalNote(d)
        if (d.id != null) ExportBlock(uiState, onEvent)
    }
}

/** Thanh nút đáy theo biến thể (chỉ khi có tax.manage): nút an toàn bên trái, nút chính bên phải; kèm lý do khi nút chính mờ. */
@Composable
private fun DeclarationBottomBar(uiState: TaxDeclarationUiState, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit) {
    val actions = barActions(uiState, d, onEvent)
    if (actions.isEmpty()) return
    AppBottomActionBar {
        uiState.barReason()?.let { BarReasonChip(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), modifier = Modifier.fillMaxWidth()) {
            actions.forEach { action ->
                val mod = Modifier.weight(1f).testTag(action.tag)
                if (action.primary) AppPrimaryButton(stringResource(action.labelRes), action.onClick, mod, action.enabled, action.loading, legibleDisabled = true)
                else AppOutlinedButton(stringResource(action.labelRes), action.onClick, mod, action.enabled, legibleDisabled = true)
            }
        }
    }
}

private class BarAction(
    val labelRes: Int,
    val tag: String,
    val primary: Boolean,
    val enabled: Boolean,
    val loading: Boolean = false,
    val onClick: () -> Unit
)

private fun barActions(s: TaxDeclarationUiState, d: TaxDeclaration, onEvent: (TaxDeclarationUiEvent) -> Unit): List<BarAction> = when {
    s.isPreview -> listOf(
        BarAction(R.string.m11_decl_btn_save_draft, "tax_decl_save_draft", true, s.writeEnabled && !s.isSavingDraft, s.isSavingDraft) { onEvent(TaxDeclarationUiEvent.OnSaveDraft) }
    )
    s.isDraft -> listOf(
        BarAction(R.string.m11_decl_btn_recompute, "tax_decl_recompute", false, s.writeEnabled && !s.isRecomputing) { onEvent(TaxDeclarationUiEvent.OnRecompute) },
        BarAction(R.string.m11_decl_btn_finalize, "tax_decl_finalize", true, s.canFinalize, s.isRecomputing) { onEvent(TaxDeclarationUiEvent.OnOpenFinalize) }
    )
    s.isNotLatest -> emptyList()
    s.isFinalized -> listOf(
        BarAction(R.string.m11_decl_btn_amend, "tax_decl_amend", d.sourceChanged == true, s.writeEnabled) { onEvent(TaxDeclarationUiEvent.OnOpenAmend) },
        BarAction(R.string.m11_decl_btn_submitted, "tax_decl_submit", true, s.writeEnabled) { onEvent(TaxDeclarationUiEvent.OnOpenSubmit) }
    )
    s.isSubmitted -> listOf(
        BarAction(R.string.m11_decl_btn_amend, "tax_decl_amend", false, s.writeEnabled) { onEvent(TaxDeclarationUiEvent.OnOpenAmend) }
    )
    else -> emptyList()
}

/** Một lý do duy nhất khiến nút chính mờ, theo thứ tự ưu tiên: gói hết hạn, mất mạng, phần chặn, số nhập chưa tính lại, chưa tới ngày chốt. */
private fun TaxDeclarationUiState.barReason(): DisabledReason? = when {
    isReadOnly -> DisabledReason.ReadOnly
    !isOnline -> DisabledReason.Offline
    isDraft -> finalizeDisabledReason
    else -> null
}

/** Chip lý do ở đầu thanh đáy (Neutral khi mất mạng, Warning với các lý do còn lại), có biểu tượng và chữ. */
@Composable
private fun BarReasonChip(reason: DisabledReason) {
    val text = when (reason) {
        DisabledReason.ReadOnly -> stringResource(R.string.m11_decl_why_read_only)
        DisabledReason.Offline -> stringResource(R.string.m11_decl_why_offline)
        DisabledReason.Blocked -> stringResource(R.string.m11_decl_why_blocked)
        DisabledReason.UnsavedInputs -> stringResource(R.string.m11_decl_why_unsaved)
        is DisabledReason.PeriodNotEnded -> stringResource(R.string.m11_decl_why_period, reason.firstDay.toDisplay())
    }
    AppStatusChip(text, if (reason == DisabledReason.Offline) ChipTone.Neutral else ChipTone.Warning, icon = Icons.Default.Info, accessible = true)
}

package com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.share.ReceiptFile
import com.pos.tax.reconciliation.core.share.shareChooser
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.ChipSize
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxDetailSkeleton
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.EinvoiceExtraChips
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.EinvoiceKindChip
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.components.EinvoiceStatusChip
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.EinvoiceAmountCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.EinvoiceFilesCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.IssueInfoCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.LinksCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.OutboxHistoryCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.AdjustInfoCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.AdjustInfoSheet
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.ReplaceCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.ReplaceSheet
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components.RetryCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceKindRes
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Hides the "replace" and "adjust buyer info" cards: SePay currently rejects both with "Chưa chọn lý do ..." and its
 * public API has no field for the reason. Set to true once SePay supports it again.
 */
private const val SHOW_CORRECTION_ACTIONS = false

/** M11-E2: chi tiết hóa đơn điện tử. Thu state, bắt effect, điều hướng. */
@Composable
fun TaxEinvoiceScreen(
    onNavigateBack: () -> Unit,
    onOpenEinvoice: (String) -> Unit,
    onOpenInvoice: (String) -> Unit,
    onOpenReturn: (String) -> Unit,
    viewModel: TaxEinvoiceViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxEinvoiceUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxEinvoiceUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is TaxEinvoiceUiEffect.CopyText -> {
                    // Nhãn clip không chứa mã; mã không được ghi log.
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.m11_einv_copy), effect.text))
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(R.string.m11_einv_copied))
                }
                is TaxEinvoiceUiEffect.ShareFile -> context.startActivity(
                    shareChooser(ReceiptFile(Uri.parse(effect.file.uriString), effect.file.mime), context.getString(R.string.m11_einv_files_share_title))
                )
                is TaxEinvoiceUiEffect.NavigateToEinvoice -> onOpenEinvoice(effect.id)
                is TaxEinvoiceUiEffect.NavigateToInvoice -> onOpenInvoice(effect.invoiceId)
                is TaxEinvoiceUiEffect.NavigateToReturn -> onOpenReturn(effect.returnId)
                TaxEinvoiceUiEffect.NavigateBack -> onNavigateBack()
            }
        }
    }

    TaxEinvoiceContent(uiState, snackbarHostState, viewModel::onEvent)
}

@Composable
fun TaxEinvoiceContent(
    uiState: TaxEinvoiceUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxEinvoiceUiEvent) -> Unit
) {
    val e = uiState.detail?.einvoice
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = e?.let { it.invoiceCode ?: stringResource(R.string.m11_einv_unknown_code) } ?: stringResource(R.string.m11_einv_title),
                    subtitle = e?.let { einvoiceKindRes(it.kind)?.let { res -> stringResource(res) } ?: it.kindCode },
                    onBack = { onEvent(TaxEinvoiceUiEvent.OnBack) }
                )
            }
        },
        bottomBar = { if (uiState.showRetryBar) RetryBar(uiState, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.noPermission) {
                TaxNoPermission()
                return@Column
            }
            TaxBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            Box(Modifier.weight(1f).fillMaxWidth()) { Body(uiState, e, onEvent) }
        }
    }
    if (uiState.replaceOpen) ReplaceSheet(uiState, onEvent)
    if (uiState.adjustOpen) AdjustInfoSheet(uiState, onEvent)
}

/** Bốn trạng thái: nội dung, không tìm thấy (404), lỗi chặn, khung xương. */
@Composable
private fun Body(uiState: TaxEinvoiceUiState, e: Einvoice?, onEvent: (TaxEinvoiceUiEvent) -> Unit) {
    when {
        e != null -> Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PosSpacing.l).testTag("einv_detail")
        ) {
            StatusStrip(e)
            EinvoiceAmountCard(e)
            if (e.status.canRetry) RetryCard(uiState, e)
            EinvoiceFilesCard(uiState, onEvent)
            LinksCard(e, onEvent)
            IssueInfoCard(e, onEvent)
            if (SHOW_CORRECTION_ACTIONS && uiState.showReplace) ReplaceCard(uiState, onEvent)
            if (SHOW_CORRECTION_ACTIONS && uiState.showAdjustInfo) AdjustInfoCard(uiState, onEvent)
            OutboxHistoryCard(uiState, onEvent)
        }
        uiState.notFound -> ArtEmptyState(
            art = { EmptyArt(Icons.Default.SearchOff, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m11_einv_err_not_found),
            modifier = Modifier.fillMaxSize().testTag("einv_not_found"),
            primary = { AppPrimaryButton(stringResource(R.string.m11_einv_back), { onEvent(TaxEinvoiceUiEvent.OnBack) }) }
        )
        uiState.loadError != null -> TaxLoadErrorState(
            error = uiState.loadError,
            title = stringResource(R.string.m11_einv_error_title),
            onRetry = { onEvent(TaxEinvoiceUiEvent.OnRetryLoad) }
        )
        else -> TaxDetailSkeleton(Modifier.testTag("einv_detail_loading"))
    }
}

/** Dải trạng thái: chip trạng thái cỡ lớn, chip loại và các chip phụ. */
@Composable
private fun StatusStrip(e: Einvoice) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            EinvoiceStatusChip(e.status, e.statusCode, size = ChipSize.Large)
            EinvoiceKindChip(e.kind, e.kindCode)
        }
        EinvoiceExtraChips(e)
    }
}

/** Thanh nút đáy: một nút chính "Thử lại gửi"; lý do mờ nằm phía trên (gói hết hạn, mất mạng, đang gửi). */
@Composable
private fun RetryBar(uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit) {
    AppBottomActionBar {
        uiState.retryWhy?.let { why ->
            AppStatusChip(
                stringResource(
                    when (why) {
                        RetryWhy.ReadOnly -> R.string.m11_einv_why_read_only
                        RetryWhy.Offline -> R.string.m11_einv_why_offline
                        RetryWhy.OutcomeUnknown -> R.string.m11_einv_why_unknown
                        RetryWhy.Sending -> R.string.m11_einv_why_sending
                    }
                ),
                if (why == RetryWhy.Offline) ChipTone.Neutral else ChipTone.Warning,
                icon = Icons.Default.Info,
                accessible = true
            )
        }
        AppPrimaryButton(
            text = stringResource(if (uiState.isRetrying) R.string.m11_einv_btn_retry_busy else R.string.m11_einv_btn_retry),
            onClick = { onEvent(TaxEinvoiceUiEvent.OnRetrySend) },
            enabled = uiState.retryEnabled,
            loading = uiState.isRetrying,
            legibleDisabled = true,
            modifier = Modifier.testTag("einv_retry")
        )
    }
}

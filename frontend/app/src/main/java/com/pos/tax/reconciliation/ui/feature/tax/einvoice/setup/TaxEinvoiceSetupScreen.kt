package com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxDetailSkeleton
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.components.CredentialsCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.components.DeleteCredentialsButton
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.safeSetupUrl
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.components.SepayGuide
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.components.SelectionCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.components.SetupStatusCard
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M11 SePay: màn kết nối hóa đơn điện tử. Thu state, bắt effect, mở liên kết SePay. */
@Composable
fun TaxEinvoiceSetupScreen(
    onNavigateBack: () -> Unit,
    viewModel: TaxEinvoiceSetupViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxEinvoiceSetupUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxEinvoiceSetupUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is TaxEinvoiceSetupUiEffect.OpenUrl -> try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(effect.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) {
                    snackbarHostState.showSnackbar(context.getString(R.string.m11_sepay_no_browser))
                }
                TaxEinvoiceSetupUiEffect.NavigateBack -> onNavigateBack()
            }
        }
    }

    TaxEinvoiceSetupContent(uiState, snackbarHostState, viewModel::onEvent)
}

@Composable
fun TaxEinvoiceSetupContent(
    uiState: TaxEinvoiceSetupUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxEinvoiceSetupUiEvent) -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m11_sepay_title),
                    subtitle = stringResource(R.string.m11_sepay_subtitle),
                    onBack = { onEvent(TaxEinvoiceSetupUiEvent.OnBack) }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.noPermission) {
                TaxNoPermission()
                return@Column
            }
            // Màn này vẫn dùng được khi gói hết hạn (máy chủ cho nhập khóa), nên không báo "chỉ đọc".
            TaxBanners(isReadOnly = false, isOnline = uiState.isOnline)
            Box(Modifier.weight(1f).fillMaxWidth()) { Body(uiState, onEvent) }
        }
    }
    if (uiState.confirmDelete) {
        AppDialog(
            title = stringResource(R.string.m11_sepay_delete_title),
            onDismiss = { onEvent(TaxEinvoiceSetupUiEvent.OnDismissDelete) },
            confirmLabel = stringResource(R.string.m11_sepay_btn_delete),
            onConfirm = { onEvent(TaxEinvoiceSetupUiEvent.OnConfirmDelete) },
            dismissLabel = stringResource(R.string.m11_einv_reg_dialog_cancel),
            destructive = true
        ) { Text(stringResource(R.string.m11_sepay_delete_msg)) }
    }
}

/** Bốn trạng thái: nội dung, lỗi chặn có thử lại, khung xương khi đang tải lần đầu. */
@Composable
private fun Body(uiState: TaxEinvoiceSetupUiState, onEvent: (TaxEinvoiceSetupUiEvent) -> Unit) {
    when {
        uiState.registration != null -> Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PosSpacing.l).testTag("sepay_setup")
        ) {
            SetupStatusCard(uiState, onEvent)
            if (uiState.status == SetupStatus.NOT_CONNECTED && uiState.canManage) {
                SepayGuide(
                    canOpenSepay = safeSetupUrl(uiState.setup?.setupUrl) != null,
                    onOpenSepay = { onEvent(TaxEinvoiceSetupUiEvent.OnOpenSetupUrl) }
                )
            }
            if (uiState.showSelection) SelectionCard(uiState, onEvent)
            if (uiState.showCredentialForm) CredentialsCard(uiState, onEvent)
            DeleteCredentialsButton(uiState, onEvent)
        }
        uiState.loadError != null -> TaxLoadErrorState(
            error = uiState.loadError,
            title = stringResource(R.string.m11_sepay_load_error),
            onRetry = { onEvent(TaxEinvoiceSetupUiEvent.OnRefresh) }
        )
        else -> TaxDetailSkeleton(Modifier.testTag("sepay_loading"))
    }
}

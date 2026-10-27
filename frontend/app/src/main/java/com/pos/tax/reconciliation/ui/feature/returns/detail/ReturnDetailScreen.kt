package com.pos.tax.reconciliation.ui.feature.returns.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.ui.common.entrance
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.returns.detail.components.ApproveReturnDialog
import com.pos.tax.reconciliation.ui.feature.returns.detail.components.RejectReturnDialog
import com.pos.tax.reconciliation.ui.feature.returns.detail.components.ReturnApprovalInfo
import com.pos.tax.reconciliation.ui.feature.returns.detail.components.ReturnDetailLineCard
import com.pos.tax.reconciliation.ui.feature.returns.detail.components.ReturnHeaderCard

/** Chi tiết một phiếu trả hàng; người có quyền duyệt xử lý phiếu chờ duyệt tại đây. */
@Composable
fun ReturnDetailScreen(
    onNavigateBack: () -> Unit,
    viewModel: ReturnDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            val message = when (effect) {
                is ReturnDetailUiEffect.ShowMessage -> effect.message
                is ReturnDetailUiEffect.ShowMessageRes -> context.getString(effect.messageRes)
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    ReturnDetailContent(
        uiState = uiState,
        isOnline = isOnline,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack
    )
}

@Composable
private fun ReturnDetailContent(
    uiState: ReturnDetailUiState,
    isOnline: Boolean,
    snackbarHostState: SnackbarHostState,
    onEvent: (ReturnDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val order = uiState.order
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.returns_detail_title),
                    subtitle = order?.summary?.returnCode,
                    onBack = onNavigateBack
                )
            }
        },
        bottomBar = {
            if (uiState.canAct) {
                AppBottomActionBar {
                    AppPrimaryButton(
                        text = stringResource(R.string.returns_detail_approve),
                        onClick = { onEvent(ReturnDetailUiEvent.OnApproveClick) },
                        enabled = isOnline && !uiState.isActing
                    )
                    AppOutlinedButton(
                        text = stringResource(R.string.returns_detail_reject),
                        onClick = { onEvent(ReturnDetailUiEvent.OnRejectClick) },
                        enabled = isOnline && !uiState.isActing
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!isOnline) OfflineBanner(stringResource(R.string.returns_offline_banner))
            when {
                uiState.isLoading && order == null -> LoadingState()
                uiState.loadError != null && order == null -> ErrorState(
                    message = uiState.loadError.orEmpty(),
                    retryLabel = stringResource(R.string.returns_retry),
                    onRetry = { onEvent(ReturnDetailUiEvent.OnRetry) }
                )
                order != null -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item { ReturnHeaderCard(order, Modifier.entrance()) }
                    item { ReturnApprovalInfo(order, Modifier.entrance(delayMillis = 60)) }
                    item {
                        Text(
                            text = stringResource(R.string.returns_detail_lines),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(order.lines, key = { it.id }) { line -> ReturnDetailLineCard(line) }
                }
            }
        }
    }

    if (uiState.showApproveDialog) {
        ApproveReturnDialog(
            loading = uiState.isActing,
            onConfirm = { onEvent(ReturnDetailUiEvent.OnApproveConfirm) },
            onDismiss = { onEvent(ReturnDetailUiEvent.OnDismissDialog) }
        )
    }
    if (uiState.showRejectDialog) {
        RejectReturnDialog(
            reason = uiState.rejectReason,
            loading = uiState.isActing,
            onReasonChange = { onEvent(ReturnDetailUiEvent.OnRejectReasonChanged(it)) },
            onConfirm = { onEvent(ReturnDetailUiEvent.OnRejectConfirm) },
            onDismiss = { onEvent(ReturnDetailUiEvent.OnDismissDialog) }
        )
    }
}

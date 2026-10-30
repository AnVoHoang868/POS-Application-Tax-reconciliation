package com.pos.tax.reconciliation.ui.feature.returns.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.ui.common.entrance
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.returns.create.components.ReturnEstimateCard
import com.pos.tax.reconciliation.ui.feature.returns.create.components.ReturnLineCard
import com.pos.tax.reconciliation.ui.feature.returns.create.components.ReturnNoticeBanner
import com.pos.tax.reconciliation.ui.feature.returns.create.components.ReturnRefundSection

/** Bước 2 của trả hàng: chọn dòng hàng, hình thức hoàn tiền rồi lập phiếu. */
@Composable
fun ReturnCreateScreen(
    onNavigateBack: () -> Unit,
    onReturnCreated: (returnId: String) -> Unit,
    viewModel: ReturnCreateViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ReturnCreateUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(effect.message)
                }
                is ReturnCreateUiEffect.Created -> onReturnCreated(effect.returnId)
            }
        }
    }

    ReturnCreateContent(
        uiState = uiState,
        isOnline = isOnline,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack
    )
}

@Composable
private fun ReturnCreateContent(
    uiState: ReturnCreateUiState,
    isOnline: Boolean,
    snackbarHostState: SnackbarHostState,
    onEvent: (ReturnCreateUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val showForm = !uiState.isLoading && uiState.loadError == null && uiState.invoice != null
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.returns_create_title),
                    subtitle = uiState.invoiceCode.takeIf { it.isNotBlank() },
                    onBack = onNavigateBack
                )
            }
        },
        bottomBar = {
            if (showForm) {
                AppBottomActionBar {
                    val errorText = uiState.formErrorRes?.let { stringResource(it) } ?: uiState.serverError
                    if (errorText != null) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    AppPrimaryButton(
                        text = stringResource(R.string.returns_create_submit),
                        onClick = { onEvent(ReturnCreateUiEvent.OnSubmit) },
                        enabled = uiState.canSubmit && isOnline,
                        loading = uiState.isSubmitting
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!isOnline) OfflineBanner(stringResource(R.string.returns_offline_banner))
            when {
                uiState.isLoading -> LoadingState()
                uiState.loadError != null -> ErrorState(
                    message = uiState.loadError.orEmpty(),
                    retryLabel = stringResource(R.string.returns_retry),
                    onRetry = { onEvent(ReturnCreateUiEvent.OnRetry) }
                )
                uiState.invoice == null -> EmptyState(
                    Icons.Default.SearchOff,
                    stringResource(R.string.returns_create_not_found)
                )
                else -> ReturnCreateForm(uiState, onEvent)
            }
        }
    }
}

@Composable
private fun ReturnCreateForm(uiState: ReturnCreateUiState, onEvent: (ReturnCreateUiEvent) -> Unit) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (uiState.hasPendingReturn) {
            item {
                ReturnNoticeBanner(
                    message = stringResource(R.string.returns_create_pending_banner),
                    icon = Icons.Default.Warning,
                    isError = true
                )
            }
        }
        if (uiState.fullReturnRequired) {
            item {
                ReturnNoticeBanner(
                    title = stringResource(R.string.returns_create_full_required_title),
                    message = stringResource(R.string.returns_create_full_required_message),
                    icon = Icons.Default.Lock
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.returns_create_lines_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        items(uiState.drafts, key = { it.line.invoiceDetailId }) { draft ->
            val id = draft.line.invoiceDetailId
            ReturnLineCard(
                draft = draft,
                locked = uiState.fullReturnRequired,
                onToggle = { onEvent(ReturnCreateUiEvent.OnToggleLine(id)) },
                onQuantityChange = { onEvent(ReturnCreateUiEvent.OnQuantityChanged(id, it)) },
                onRestockChange = { onEvent(ReturnCreateUiEvent.OnRestockChanged(id, it)) },
                onReasonChange = { onEvent(ReturnCreateUiEvent.OnLineReasonChanged(id, it)) }
            )
        }
        item {
            ReturnRefundSection(
                method = uiState.refundMethod,
                accounts = uiState.visibleAccounts,
                accountId = uiState.accountId,
                reason = uiState.reason,
                onMethodSelect = { onEvent(ReturnCreateUiEvent.OnMethodSelected(it)) },
                onAccountSelect = { onEvent(ReturnCreateUiEvent.OnAccountSelected(it)) },
                onReasonChange = { onEvent(ReturnCreateUiEvent.OnReasonChanged(it)) }
            )
        }
        item { ReturnEstimateCard(uiState.estimateTotal, Modifier.entrance(delayMillis = 60)) }
    }
}

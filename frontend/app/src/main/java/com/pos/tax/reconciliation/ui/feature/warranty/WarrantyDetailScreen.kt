package com.pos.tax.reconciliation.ui.feature.warranty

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.ArtErrorState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.ErrorKind
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.warranty.components.WarrantyCustomerCard
import com.pos.tax.reconciliation.ui.feature.warranty.components.WarrantyDetailSkeleton
import com.pos.tax.reconciliation.ui.feature.warranty.components.WarrantyDeviceReceipt
import com.pos.tax.reconciliation.ui.feature.warranty.components.WarrantyStatusCard
import com.pos.tax.reconciliation.ui.theme.CashflowKind

/** M6-W2: chi tiết thiết bị (chỉ đọc; không liên kết sang hóa đơn hay phiếu trả). */
@Composable
fun WarrantyDetailScreen(
    onNavigateBack: () -> Unit,
    onNotFound: () -> Unit,
    viewModel: WarrantyDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(online) { viewModel.onEvent(WarrantyDetailUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                WarrantyDetailUiEffect.NotFound -> {
                    // 404 có thể đến khi màn còn đang chuyển cảnh (chưa RESUMED): popBackStackSafely sẽ bỏ qua; chờ RESUMED rồi mới về W1.
                    lifecycleOwner.lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
                    onNotFound()
                }
                WarrantyDetailUiEffect.RefreshFailed -> snackbarHostState.showRetry(context.getString(R.string.m6_detail_refresh_failed), context.getString(R.string.m6_error_retry)) {
                    viewModel.onEvent(WarrantyDetailUiEvent.OnRetry)
                }
                WarrantyDetailUiEffect.ShareFailed -> snackbarHostState.showRetry(context.getString(R.string.m6_share_failed), context.getString(R.string.m6_error_retry)) {
                    viewModel.onEvent(WarrantyDetailUiEvent.OnShare)
                }
                is WarrantyDetailUiEffect.ShareReady -> context.startActivity(effect.intent)
            }
        }
    }
    WarrantyDetailContent(uiState, online, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

private suspend fun SnackbarHostState.showRetry(message: String, action: String, onRetry: () -> Unit) {
    currentSnackbarData?.dismiss()
    if (showSnackbar(message, actionLabel = action) == SnackbarResult.ActionPerformed) onRetry()
}

@Composable
fun WarrantyDetailContent(
    uiState: WarrantyDetailUiState,
    online: Boolean,
    snackbarHostState: SnackbarHostState,
    onEvent: (WarrantyDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = { AppHero { AppHeroTopBar(title = stringResource(R.string.m6_detail_title), onBack = onNavigateBack) } },
        bottomBar = { if (!uiState.noPermission && !uiState.notFound) ShareBar(uiState, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!online) OfflineBanner(stringResource(R.string.m6_offline_banner))
            if (uiState.isRefreshing && uiState.item != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            DetailBody(uiState, onEvent, onNavigateBack)
        }
    }
}

@Composable
private fun DetailBody(uiState: WarrantyDetailUiState, onEvent: (WarrantyDetailUiEvent) -> Unit, onBack: () -> Unit) {
    val item = uiState.item
    when {
        uiState.noPermission -> ArtEmptyState(
            art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m6_err_permission),
            modifier = Modifier.fillMaxSize(),
            primary = { Button(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.m6_err_back_to_menu)) } }
        )
        uiState.notFound && item == null -> ArtEmptyState(
            art = { EmptyArt(Icons.Default.Inventory2, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m6_detail_not_found),
            modifier = Modifier.fillMaxSize(),
            primary = { Button(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.m6_detail_back_to_list)) } }
        )
        uiState.loadError != null && item == null -> ArtErrorState(
            kind = if (uiState.loadError == WarrantyLoadError.Network) ErrorKind.Network else ErrorKind.Server,
            title = stringResource(if (uiState.loadError == WarrantyLoadError.Network) R.string.m6_error_network_title else R.string.m6_error_title),
            message = stringResource(R.string.m6_error_title),
            retryLabel = stringResource(R.string.m6_error_retry),
            onRetry = { onEvent(WarrantyDetailUiEvent.OnRetry) }
        )
        item == null -> WarrantyDetailSkeleton(Modifier.padding(16.dp).testTag("m6_detail_skeleton"))
        else -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uiState.showStale) {
                Text(
                    stringResource(R.string.m6_stale_at, uiState.loadedAt.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            WarrantyStatusCard(item)
            WarrantyDeviceReceipt(item)
            WarrantyCustomerCard(item)
            Text(stringResource(R.string.m6_detail_today_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ShareBar(uiState: WarrantyDetailUiState, onEvent: (WarrantyDetailUiEvent) -> Unit) {
    AppBottomActionBar {
        Button(
            onClick = { onEvent(WarrantyDetailUiEvent.OnShare) },
            enabled = uiState.canShare,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        ) {
            if (uiState.isSharing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Text(stringResource(R.string.m6_share_creating), modifier = Modifier.padding(start = 8.dp))
            } else {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.m6_share_image), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

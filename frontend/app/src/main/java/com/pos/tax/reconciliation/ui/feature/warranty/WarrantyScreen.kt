package com.pos.tax.reconciliation.ui.feature.warranty

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.warranty.components.WarrantyListBody
import com.pos.tax.reconciliation.ui.feature.warranty.components.WarrantySearchBarState
import com.pos.tax.reconciliation.ui.feature.warranty.components.WarrantySearchHeader

/** Kết quả W3/W2 trả về W1 qua savedStateHandle của mục này; W1 đọc một lần rồi xóa. */
data class WarrantyNavResults(
    val scannedCode: String? = null,
    val scanManual: Boolean = false,
    val detailMissing: Boolean = false
)

/** M6-W1: tra cứu bảo hành (chỉ đọc). */
@Composable
fun WarrantyScreen(
    onNavigateBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenScanner: () -> Unit,
    results: WarrantyNavResults = WarrantyNavResults(),
    onResultsConsumed: () -> Unit = {},
    viewModel: WarrantyViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val focusRequester = remember { FocusRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(online) { viewModel.onEvent(WarrantyUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(WarrantyUiEvent.OnResumed) }
    LaunchedEffect(results) {
        when {
            results.scannedCode != null -> viewModel.onEvent(WarrantyUiEvent.OnScanned(results.scannedCode))
            results.scanManual -> viewModel.onEvent(WarrantyUiEvent.OnManualEntry)
            results.detailMissing -> viewModel.onEvent(WarrantyUiEvent.OnDetailNotFound)
            else -> return@LaunchedEffect
        }
        onResultsConsumed()
    }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is WarrantyUiEffect.NavigateToDetail -> onOpenDetail(effect.invoiceDetailId)
                WarrantyUiEffect.OpenScanner -> onOpenScanner()
                WarrantyUiEffect.FocusQuery -> runCatching { focusRequester.requestFocus() }
                is WarrantyUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val text = effect.arg?.let { context.getString(effect.messageRes, it) } ?: context.getString(effect.messageRes)
                    // Không chặn vòng thu effect: thông báo mới thay ngay thông báo cũ, không xếp hàng.
                    scope.launch { snackbarHostState.showSnackbar(text, duration = androidx.compose.material3.SnackbarDuration.Short) }
                }
            }
        }
    }

    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    WarrantyContent(uiState, hasCamera, online, snackbarHostState, focusRequester, viewModel::onEvent, onNavigateBack)
}

@Composable
fun WarrantyContent(
    uiState: WarrantyUiState,
    hasCamera: Boolean,
    online: Boolean,
    snackbarHostState: SnackbarHostState,
    focusRequester: FocusRequester,
    onEvent: (WarrantyUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val listState = rememberLazyListState()
    val searchState = WarrantySearchBarState(
        query = uiState.queryText,
        errorText = uiState.queryErrorRes?.let { stringResource(it) },
        canSearch = uiState.canSearch && !uiState.noPermission,
        isSearching = uiState.isLoading && uiState.isSearchMode,
        counterText = if (uiState.showCounter) stringResource(R.string.m6_input_counter, uiState.queryText.length) else null,
        showTip = !uiState.isSearchMode && uiState.queryText.isEmpty(),
        hasCamera = hasCamera
    )
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            WarrantySearchHeader(
                title = stringResource(R.string.m6_title),
                subtitle = stringResource(R.string.m6_subtitle),
                state = searchState,
                focusRequester = focusRequester,
                onBack = onNavigateBack,
                onQueryChange = { onEvent(WarrantyUiEvent.OnQueryChanged(it)) },
                onSearch = { onEvent(WarrantyUiEvent.OnSearch) },
                onClear = { onEvent(WarrantyUiEvent.OnClear) },
                onScan = { onEvent(WarrantyUiEvent.OnScanClicked) }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!online) OfflineBanner(stringResource(R.string.m6_offline_banner))
            // Cùng banner: thời điểm lần tải thành công gần nhất, kết quả đang hiện có thể đã cũ.
            if (uiState.showStale) {
                androidx.compose.material3.Text(
                    stringResource(R.string.m6_stale_at, uiState.loadedAt.orEmpty()),
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                )
            }
            WarrantyListBody(uiState, listState, onEvent, onBackToMenu = onNavigateBack, modifier = Modifier.weight(1f))
        }
    }
}

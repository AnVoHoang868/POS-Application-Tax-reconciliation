package com.pos.tax.reconciliation.ui.feature.reconciliation.unverified

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.LoadMoreOnNearEnd
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFormat
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPrimaryAction
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.NoPermissionContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.PlanUnsupportedContent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconBanners
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components.ReconOutlinedAction

/** M10-S4 "Chưa thấy tiền về": danh sách chỉ đọc các khoản xác nhận thủ công quá hạn. */
@Composable
fun UnverifiedScreen(
    onNavigateBack: () -> Unit,
    onOpenInvoice: (String) -> Unit,
    onOpenImport: () -> Unit,
    viewModel: UnverifiedViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(online) { viewModel.onEvent(UnverifiedUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(UnverifiedUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is UnverifiedUiEffect.NavigateToInvoice -> onOpenInvoice(effect.invoiceId)
                UnverifiedUiEffect.NavigateToImport -> onOpenImport()
                UnverifiedUiEffect.Close -> onNavigateBack()
                is UnverifiedUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
            }
        }
    }
    UnverifiedContent(state, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun UnverifiedContent(
    state: UnverifiedUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (UnverifiedUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.recon_unv_title),
                    subtitle = subtitleText(state),
                    onBack = onNavigateBack,
                    bottomPadding = 16.dp
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ReconBanners(isReadOnly = state.isReadOnly, isOnline = state.isOnline)
            when {
                state.planUnsupported -> PlanUnsupportedContent(onBack = onNavigateBack)
                !state.permissionsLoaded -> LoadingState()
                !state.canUse -> NoPermissionContent(onBack = onNavigateBack)
                else -> UnverifiedBody(state, onEvent, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun subtitleText(state: UnverifiedUiState): String? = when {
    !state.canUse || state.loading || state.loadError != null || state.items.isEmpty() -> null
    state.hasMore -> stringResource(R.string.recon_unv_subtitle_more, state.items.size)
    else -> stringResource(R.string.recon_unv_subtitle, state.items.size)
}

@Composable
private fun UnverifiedBody(state: UnverifiedUiState, onEvent: (UnverifiedUiEvent) -> Unit, modifier: Modifier) {
    Box(modifier.fillMaxWidth()) {
        when {
            state.loading -> SkeletonRows(count = 6, modifier = Modifier.padding(16.dp), tag = "recon_skeleton")
            state.loadError != null -> UnverifiedMessage(
                icon = Icons.Default.ErrorOutline,
                title = stringResource(
                    if (state.loadError == ReconIssue.NETWORK) R.string.recon_err_network else R.string.recon_common_load_error
                ),
                message = null,
                actionLabel = stringResource(R.string.recon_common_retry),
                actionEnabled = true,
                onAction = { onEvent(UnverifiedUiEvent.OnRetry) }
            )
            state.isEmpty -> UnverifiedMessage(
                icon = Icons.Default.CheckCircle,
                title = stringResource(R.string.recon_unv_empty_title),
                message = stringResource(R.string.recon_unv_empty_message),
                actionLabel = stringResource(R.string.recon_unv_btn_import),
                actionEnabled = state.importEnabled,
                onAction = { onEvent(UnverifiedUiEvent.OnImportClicked) }
            )
            else -> UnverifiedList(state, onEvent)
        }
    }
}

/** Trạng thái rỗng và lỗi: biểu tượng, câu hướng dẫn bước tiếp, nút hành động. */
@Composable
private fun UnverifiedMessage(
    icon: ImageVector,
    title: String,
    message: String?,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(32.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        if (message != null) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ReconPrimaryAction(actionLabel, onAction, enabled = actionEnabled)
    }
}

@Composable
private fun UnverifiedList(state: UnverifiedUiState, onEvent: (UnverifiedUiEvent) -> Unit) {
    val listState = rememberLazyListState()
    LoadMoreOnNearEnd(listState = listState, hasMore = state.hasMore && !state.loadMoreError, key = state.nextCursor) {
        onEvent(UnverifiedUiEvent.OnLoadMore)
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().testTag("recon_unverified_list")
    ) {
        item(key = "intro") { IntroAndLastImport(state, onEvent) }
        items(state.items, key = { it.paymentId }) { item ->
            UnverifiedCard(item, onOpen = { onEvent(UnverifiedUiEvent.OnOpenInvoice(item.invoiceId)) })
        }
        item(key = "footer") {
            when {
                state.loadingMore -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                state.loadMoreError -> ReconOutlinedAction(
                    text = stringResource(R.string.recon_common_load_more_error),
                    onClick = { onEvent(UnverifiedUiEvent.OnRetryLoadMore) },
                    modifier = Modifier.fillMaxWidth()
                )
                !state.hasMore -> Text(
                    text = stringResource(R.string.recon_unv_footer_end, state.items.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                )
            }
        }
    }
}

/** Khối giải thích (nền cảnh báo, kèm biểu tượng) và dòng "Sao kê nhập gần nhất" cùng nút nhập sao kê. */
@Composable
private fun IntroAndLastImport(state: UnverifiedUiState, onEvent: (UnverifiedUiEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.recon_unv_intro, state.graceHours),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        state.lastImport?.let { last ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val whenText = last.iso?.let { ReconFormat.dateTime(it) }?.takeIf { it.isNotEmpty() }
                        ?: stringResource(R.string.recon_unv_last_import_never)
                    Text(
                        text = stringResource(R.string.recon_unv_last_import, whenText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (last.stale) {
                        AppStatusChip(
                            text = stringResource(R.string.recon_unv_last_import_stale),
                            tone = ChipTone.Warning,
                            icon = Icons.Default.Warning
                        )
                    }
                }
                TextButton(
                    onClick = { onEvent(UnverifiedUiEvent.OnImportClicked) },
                    enabled = state.importEnabled,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.recon_unv_btn_import)) }
            }
        }
    }
}

/**
 * Thẻ khoản quá hạn (cao >= 80dp, chạm cả thẻ mở hóa đơn). Chỉ đọc: không có nút thu hồi, hủy hay xác nhận lại. Chip vàng
 * "QUÁ HẠN" luôn kèm chữ.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnverifiedCard(item: UnverifiedPayment, onOpen: () -> Unit) {
    AppSurfaceCard(onClick = onOpen) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.invoiceCode,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = ReconFormat.money(item.paymentAmount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            item.transferCode?.let {
                Text(
                    text = stringResource(R.string.recon_unv_transfer_code, it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val confirmedAt = ReconFormat.dateTime(item.confirmedAtIso)
            if (confirmedAt.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.recon_unv_confirmed_at, confirmedAt) +
                        (item.confirmedByName?.let { " · " + stringResource(R.string.recon_unv_confirmed_by, it) }.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (item.accountName.isNotBlank()) {
                Text(
                    text = stringResource(R.string.recon_unv_account, item.accountName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val overdue = OverdueLabel.of(item.overdueHours)
                AppStatusChip(
                    text = stringResource(
                        if (overdue.inDays) R.string.recon_unv_overdue_days else R.string.recon_unv_overdue_hours,
                        overdue.value
                    ),
                    tone = ChipTone.Warning,
                    icon = Icons.Default.Warning
                )
                TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.recon_common_open_invoice))
                }
            }
        }
    }
}

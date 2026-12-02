package com.pos.tax.reconciliation.ui.feature.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPullRefresh
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.AppStatusBanners
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadMoreOnNearEnd
import com.pos.tax.reconciliation.ui.common.SkeletonRows
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.notifications.components.NotificationCard
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val ENTRANCE_ITEMS = 8
private const val SKELETON_ROWS = 5

/** Màn thông báo: nhóm theo ngày, lọc chưa đọc, bấm để mở màn liên quan, đánh dấu đã đọc. */
@Composable
fun NotificationScreen(
    onNavigateBack: () -> Unit,
    onNavigate: (String) -> Unit,
    viewModel: NotificationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(NotificationUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is NotificationUiEffect.Navigate -> onNavigate(effect.route)
                is NotificationUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
            }
        }
    }

    NotificationContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = { event ->
            // Đã mở trong ứng dụng thì bỏ thông báo hệ thống tương ứng (cùng mã với PosMessagingService).
            if (event is NotificationUiEvent.OnItemClicked) {
                NotificationManagerCompat.from(context).cancel(event.item.id.hashCode())
            }
            viewModel.onEvent(event)
        },
        onNavigateBack = onNavigateBack
    )
}

@Composable
private fun NotificationContent(
    uiState: NotificationUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (NotificationUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val online by rememberIsOnline()
    if (uiState.showMarkAllConfirm) {
        AppDialog(
            title = stringResource(R.string.noti_confirm_title),
            onDismiss = { onEvent(NotificationUiEvent.OnMarkAllDismissed) },
            confirmLabel = stringResource(R.string.noti_confirm_action),
            onConfirm = { onEvent(NotificationUiEvent.OnMarkAllConfirmed) },
            icon = Icons.Default.DoneAll,
            dismissLabel = stringResource(R.string.noti_confirm_cancel)
        ) { DialogMessage(stringResource(R.string.noti_confirm_message)) }
    }
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.noti_title),
                    subtitle = stringResource(R.string.noti_subtitle),
                    onBack = onNavigateBack,
                    trailing = {
                        val label = stringResource(R.string.noti_mark_all_read)
                        IconButton(
                            onClick = { onEvent(NotificationUiEvent.OnMarkAllClicked) },
                            enabled = uiState.hasUnread,
                            modifier = Modifier.size(48.dp).semantics { contentDescription = label }
                        ) {
                            Icon(
                                Icons.Default.DoneAll, contentDescription = null,
                                tint = if (uiState.hasUnread) AppWhite else AppWhite.copy(alpha = 0.4f)
                            )
                        }
                    }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            AppStatusBanners(isOnline = online, offlineText = stringResource(R.string.noti_offline_banner))
            AppSegmentedControl(
                options = listOf(
                    NotificationFilter.All to stringResource(R.string.noti_filter_all),
                    NotificationFilter.Unread to stringResource(R.string.noti_filter_unread)
                ),
                selected = uiState.filter,
                onSelect = { onEvent(NotificationUiEvent.OnFilterSelected(it)) },
                modifier = Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.m)
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoading && uiState.items.isEmpty() ->
                        SkeletonRows(SKELETON_ROWS, Modifier.padding(horizontal = PosSpacing.l))
                    uiState.loadError && uiState.items.isEmpty() -> ErrorState(
                        message = stringResource(R.string.noti_error_load),
                        retryLabel = stringResource(R.string.noti_retry),
                        onRetry = { onEvent(NotificationUiEvent.OnRefresh) }
                    )
                    uiState.items.isEmpty() -> EmptyContent(uiState.filter)
                    else -> NotificationList(uiState, onEvent)
                }
            }
        }
    }
}

@Composable
private fun EmptyContent(filter: NotificationFilter) {
    if (filter == NotificationFilter.Unread) {
        EmptyState(Icons.Default.NotificationsNone, stringResource(R.string.noti_empty_unread_title))
    } else {
        EmptyState(
            Icons.Default.NotificationsNone,
            stringResource(R.string.noti_empty_title),
            message = stringResource(R.string.noti_empty_message)
        )
    }
}

@Composable
private fun NotificationList(uiState: NotificationUiState, onEvent: (NotificationUiEvent) -> Unit) {
    val listState = rememberLazyListState()
    LoadMoreOnNearEnd(listState, hasMore = uiState.nextCursor != null, key = uiState.nextCursor) {
        onEvent(NotificationUiEvent.OnLoadMore)
    }
    // Mốc "bây giờ" lấy một lần mỗi lần danh sách đổi, để tiêu đề nhóm và nhãn thời gian nhất quán trong một khung hình.
    val now = remember(uiState.items) { System.currentTimeMillis() }
    val rows = remember(uiState.items, now) { groupByDay(uiState.items, now) }
    AppPullRefresh(isLoading = uiState.isLoading, onRefresh = { onEvent(NotificationUiEvent.OnRefresh) }) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
            contentPadding = PaddingValues(start = PosSpacing.l, end = PosSpacing.l, bottom = PosSpacing.xl),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(rows, key = { _, row ->
                when (row) {
                    is NotificationRow.Header -> "h_${row.group}"
                    is NotificationRow.Item -> row.notification.id
                }
            }) { index, row ->
                when (row) {
                    is NotificationRow.Header -> DayHeader(row.group)
                    is NotificationRow.Item -> NotificationItemRow(row.notification, index, now, onEvent)
                }
            }
            if (uiState.isLoadingMore) {
                item(key = "loading_more") {
                    Box(Modifier.fillMaxWidth().padding(PosSpacing.m), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationItemRow(item: AppNotification, index: Int, now: Long, onEvent: (NotificationUiEvent) -> Unit) {
    val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
    NotificationCard(item = item, nowMillis = now, onClick = { onEvent(NotificationUiEvent.OnItemClicked(item)) }, modifier = entrance)
}

@Composable
private fun DayHeader(group: DayGroup) {
    val res = when (group) {
        DayGroup.Today -> R.string.noti_day_today
        DayGroup.Yesterday -> R.string.noti_day_yesterday
        DayGroup.Earlier -> R.string.noti_day_earlier
    }
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = PosSpacing.s, start = PosSpacing.xs).semantics { heading() }
    )
}

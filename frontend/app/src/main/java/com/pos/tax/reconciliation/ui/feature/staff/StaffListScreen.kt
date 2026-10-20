package com.pos.tax.reconciliation.ui.feature.staff

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.staff.components.StaffActionsSheet
import com.pos.tax.reconciliation.ui.feature.staff.components.StaffFormScreen
import com.pos.tax.reconciliation.ui.feature.staff.components.StaffItemCard
import com.pos.tax.reconciliation.ui.feature.staff.components.StaffStatsRow
import kotlinx.coroutines.launch

/**
 * Màn quản lý nhân viên: route riêng (không nằm trong Dashboard).
 * Thêm / sửa nhân viên là một màn toàn màn hình trượt đè lên danh sách (không còn là hộp thoại); trạng thái form
 * vẫn là `StaffDialog.Form` trong ViewModel nên logic nhập, kiểm tra và gửi không đổi.
 */
@Composable
fun StaffListScreen(
    viewModel: StaffListViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is StaffListUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }

    val form = uiState.dialog as? StaffDialog.Form
    // Nút Back khi đang ở màn thêm/sửa: đóng form (ViewModel tự bỏ qua nếu đang gửi dữ liệu).
    BackHandler(enabled = form != null) { viewModel.onEvent(StaffListUiEvent.OnDismissDialog) }

    // Giữ lại form cuối cùng để màn thêm/sửa còn nội dung trong lúc trượt ra.
    val lastForm = remember { arrayOfNulls<StaffDialog.Form>(1) }
    if (form != null) lastForm[0] = form

    Box(modifier = Modifier.fillMaxSize()) {
        StaffListContent(
            uiState = uiState,
            onEvent = viewModel::onEvent,
            onNavigateBack = onNavigateBack,
            snackbarHostState = snackbarHostState
        )
        AnimatedVisibility(
            visible = form != null,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut()
        ) {
            val shown = lastForm[0]
            if (shown != null) {
                // Chặn thao tác chạm xuống danh sách phía sau trong lúc màn thêm/sửa hiện.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    StaffFormScreen(
                        form = shown,
                        uiState = uiState,
                        onEvent = viewModel::onEvent,
                        snackbarHostState = snackbarHostState
                    )
                }
            }
        }
    }
    StaffDialogs(uiState = uiState, onEvent = viewModel::onEvent)
}

@Composable
private fun StaffListContent(
    uiState: StaffListUiState,
    onEvent: (StaffListUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    var actionTarget by remember { mutableStateOf<UserProfile?>(null) }
    val showStats = uiState.canManage && uiState.staffList.isNotEmpty() && uiState.loadError == null

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
          Column {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(id = R.string.staff_screen_title),
                    subtitle = stringResource(id = R.string.m1_staff_subtitle),
                    onBack = onNavigateBack,
                    // chừa chỗ để hàng thống kê đè lên mép dưới của đầu trang
                    bottomPadding = if (showStats) 48.dp else 16.dp
                )
            }
            if (showStats) {
                // Vẽ sau đầu trang nên nằm đè lên mép dưới của nó.
                StaffStatsRow(
                    staffList = uiState.staffList,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val pull = 30.dp.roundToPx()
                            layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) {
                                placeable.placeRelative(0, -pull)
                            }
                        }
                )
            }
          }
        },
        floatingActionButton = {
            if (uiState.canManage && uiState.staffList.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { onEvent(StaffListUiEvent.OnAddClick) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                    text = { Text(stringResource(id = R.string.m1_staff_btn_add)) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            when {
                uiState.isLoading && uiState.staffList.isEmpty() -> LoadingState()

                uiState.loadError != null && uiState.staffList.isEmpty() -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(id = R.string.m1_retry),
                    onRetry = { onEvent(StaffListUiEvent.OnRefresh) }
                )

                !uiState.canManage -> EmptyState(
                    icon = Icons.Default.Lock,
                    title = stringResource(id = R.string.m1_staff_no_access)
                )

                uiState.staffList.isEmpty() -> EmptyState(
                    icon = Icons.Default.Badge,
                    title = stringResource(id = R.string.staff_empty_list),
                    actionLabel = stringResource(id = R.string.m1_staff_btn_add),
                    onAction = { onEvent(StaffListUiEvent.OnAddClick) }
                )

                else -> {
                    var query by rememberSaveable { mutableStateOf("") }
                    val visible = remember(uiState.staffList, query) {
                        val q = query.trim()
                        if (q.isEmpty()) uiState.staffList
                        else uiState.staffList.filter {
                            it.fullName.contains(q, ignoreCase = true) || it.username.contains(q, ignoreCase = true) ||
                                (it.email?.contains(q, ignoreCase = true) == true)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    AppSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = stringResource(R.string.ux_staff_search_hint),
                        clearDescription = stringResource(R.string.m2_search_clear),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (visible.isEmpty()) {
                        EmptyState(Icons.Default.SearchOff, stringResource(R.string.ux_staff_empty_search))
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            // chừa chỗ cho nút nổi để dòng cuối không bị che
                            contentPadding = PaddingValues(bottom = 96.dp)
                        ) {
                            items(visible, key = { it.id }) { staff ->
                                StaffItemCard(
                                    staff = staff,
                                    canAct = uiState.canManage &&
                                        staff.role != UserRole.ADMIN &&
                                        staff.id != uiState.currentUserId,
                                    onMoreClick = { actionTarget = staff }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { target ->
        StaffActionsSheet(
            staff = target,
            onDismiss = { actionTarget = null },
            onEvent = onEvent
        )
    }
}

package com.pos.tax.reconciliation.ui.feature.staff

import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import com.pos.tax.reconciliation.ui.common.AppSearchField
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.staff.components.StaffItemCard
import com.pos.tax.reconciliation.ui.feature.staff.components.StaffStatsRow
import kotlinx.coroutines.launch

/** Màn quản lý nhân viên: route riêng (không nằm trong Dashboard). */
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

    StaffListContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    )
    StaffDialogs(uiState = uiState, onEvent = viewModel::onEvent)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StaffListContent(
    uiState: StaffListUiState,
    onEvent: (StaffListUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.staff_screen_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(id = R.string.m1_back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            if (uiState.canManage && uiState.staffList.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { onEvent(StaffListUiEvent.OnAddClick) },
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
            Text(
                text = stringResource(id = R.string.m1_staff_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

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
                    StaffStatsRow(staffList = uiState.staffList)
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
                                    onEvent = onEvent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

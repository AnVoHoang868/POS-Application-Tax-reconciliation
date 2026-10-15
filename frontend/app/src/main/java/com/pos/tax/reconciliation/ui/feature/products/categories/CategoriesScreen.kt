package com.pos.tax.reconciliation.ui.feature.products.categories

import com.pos.tax.reconciliation.ui.feature.products.categories.components.CategoryActionsSheet
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppHero
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.layout
import com.pos.tax.reconciliation.ui.feature.products.components.CategorySearchField
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.products.components.matchesSearch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.boldArgText
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.products.categories.components.CategoryRow
import kotlinx.coroutines.launch

@Composable
fun CategoriesScreen(
    viewModel: CategoriesViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is CategoriesUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }

    CategoriesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoriesContent(
    uiState: CategoriesUiState,
    onEvent: (CategoriesUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    var actionTarget by remember { mutableStateOf<Category?>(null) }
    // Tìm / lọc danh mục chỉ là thao tác hiển thị trên danh sách đã tải, không đụng tới ViewModel.
    var query by rememberSaveable { mutableStateOf("") }
    var segment by rememberSaveable { mutableStateOf(SEG_ALL) }
    val showSearch = uiState.categories.size >= SEARCH_FROM
    val hiddenCount = uiState.categories.count { !it.isActive }
    val visible = uiState.categories.filter { c ->
        (segment == SEG_ALL || (segment == SEG_ACTIVE && c.isActive) || (segment == SEG_HIDDEN && !c.isActive)) &&
            (c.name.matchesSearch(query) || (c.description?.matchesSearch(query) == true))
    }.takeIf { showSearch } ?: uiState.categories

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            if (showSearch) {
                Column {
                    AppHero {
                        AppHeroTopBar(
                            title = stringResource(R.string.m2_cat_title),
                            subtitle = stringResource(R.string.prod_ui_cat_count, uiState.categories.size),
                            onBack = onNavigateBack,
                            // chừa chỗ để ô tìm kiếm đè lên mép dưới của đầu trang
                            bottomPadding = 44.dp
                        )
                    }
                    CategorySearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = stringResource(R.string.prod_ui_cat_search_hint),
                        large = true,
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
            } else {
                AppHero { AppHeroTopBar(title = stringResource(R.string.m2_cat_title), onBack = onNavigateBack) }
            }
        },
        floatingActionButton = {
            if (uiState.canWrite && uiState.categories.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { onEvent(CategoriesUiEvent.OnAddClick) },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.m2_cat_add)) }
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading && uiState.categories.isEmpty() -> LoadingState()
                uiState.loadError != null && uiState.categories.isEmpty() -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(CategoriesUiEvent.OnRefresh) }
                )
                uiState.categories.isEmpty() -> EmptyState(
                    icon = Icons.Default.Category,
                    title = stringResource(R.string.m2_cat_empty),
                    message = stringResource(R.string.m2_cat_empty_message),
                    actionLabel = if (uiState.canWrite) stringResource(R.string.m2_cat_add) else null,
                    onAction = if (uiState.canWrite) ({ onEvent(CategoriesUiEvent.OnAddClick) }) else null
                )
                else -> Column(Modifier.fillMaxSize()) {
                    if (showSearch) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                        ) {
                            PillChip(
                                label = stringResource(R.string.prod_ui_cat_seg_all, uiState.categories.size),
                                selected = segment == SEG_ALL,
                                onClick = { segment = SEG_ALL }
                            )
                            PillChip(
                                label = stringResource(R.string.prod_ui_cat_seg_visible, uiState.categories.size - hiddenCount),
                                selected = segment == SEG_ACTIVE,
                                onClick = { segment = SEG_ACTIVE }
                            )
                            PillChip(
                                label = stringResource(R.string.prod_ui_cat_seg_hidden, hiddenCount),
                                selected = segment == SEG_HIDDEN,
                                onClick = { segment = SEG_HIDDEN }
                            )
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (visible.isEmpty()) {
                            EmptyState(
                                icon = Icons.Default.SearchOff,
                                title = stringResource(R.string.prod_ui_cat_none_title),
                                message = query.trim().takeIf { it.isNotEmpty() }
                                    ?.let { stringResource(R.string.prod_ui_cat_none_message, it) },
                                actionLabel = if (uiState.canWrite) stringResource(R.string.m2_cat_add) else null,
                                onAction = if (uiState.canWrite) ({ onEvent(CategoriesUiEvent.OnAddClick) }) else null
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (!showSearch) {
                                    item {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.Top,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                .padding(13.dp)
                                        ) {
                                            Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                            Text(
                                                text = stringResource(R.string.m2_cat_intro),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                } else if (query.isNotBlank()) {
                                    item {
                                        Text(
                                            text = stringResource(R.string.prod_ui_cat_results, visible.size, query.trim()),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }
                                items(visible, key = { it.id }) { category ->
                                    CategoryRow(category, uiState.canWrite, onEvent, onMore = { actionTarget = it })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { target ->
        CategoryActionsSheet(category = target, onDismiss = { actionTarget = null }, onEvent = onEvent)
    }

    // Thêm / sửa danh mục: bảng trượt lên, dùng lại các sự kiện của hộp thoại cũ.
    uiState.form?.let { form ->
        ModalBottomSheet(
            onDismissRequest = { onEvent(CategoriesUiEvent.OnDismissDialog) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(if (form.editing == null) R.string.m2_cat_add else R.string.m2_cat_edit),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                AppTextField(
                    value = form.name,
                    onValueChange = { onEvent(CategoriesUiEvent.OnNameChanged(it)) },
                    label = stringResource(R.string.m2_cat_name),
                    error = form.nameError,
                    capitalization = KeyboardCapitalization.Sentences,
                    maxLength = 255,
                    modifier = Modifier.fillMaxWidth()
                )
                AppTextField(
                    value = form.description,
                    onValueChange = { onEvent(CategoriesUiEvent.OnDescriptionChanged(it)) },
                    label = stringResource(R.string.m2_cat_description),
                    helper = stringResource(R.string.m1_field_optional),
                    imeAction = ImeAction.Done,
                    onImeAction = { onEvent(CategoriesUiEvent.OnSubmitForm) },
                    maxLength = 500,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(2.dp))
                AppPrimaryButton(
                    text = stringResource(R.string.common_save),
                    onClick = { onEvent(CategoriesUiEvent.OnSubmitForm) },
                    loading = uiState.isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    uiState.deleting?.let { target ->
        AppDialog(
            title = stringResource(R.string.m2_cat_delete_title),
            icon = Icons.Default.Delete,
            destructive = true,
            centered = true,
            onDismiss = { onEvent(CategoriesUiEvent.OnDismissDialog) },
            confirmLabel = stringResource(R.string.m1_btn_delete),
            dismissLabel = stringResource(R.string.m1_btn_cancel),
            onConfirm = { onEvent(CategoriesUiEvent.OnConfirmDelete) },
            loading = uiState.isSubmitting
        ) {
            DialogMessage(boldArgText(R.string.prod_ui_cat_delete_message, target.name), centered = true)
        }
    }
}

/** Từ ngần này danh mục trở lên mới hiện ô tìm và chip lọc để màn ít danh mục vẫn gọn như cũ. */
private const val SEARCH_FROM = 8
private const val SEG_ALL = 0
private const val SEG_ACTIVE = 1
private const val SEG_HIDDEN = 2

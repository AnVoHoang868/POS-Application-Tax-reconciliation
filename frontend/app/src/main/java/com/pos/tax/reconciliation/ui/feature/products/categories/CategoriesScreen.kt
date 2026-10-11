package com.pos.tax.reconciliation.ui.feature.products.categories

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
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.m2_cat_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m1_back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            if (uiState.canWrite) {
                ExtendedFloatingActionButton(
                    onClick = { onEvent(CategoriesUiEvent.OnAddClick) },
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
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                .padding(12.dp)
                        ) {
                            Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(R.string.m2_cat_intro),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    items(uiState.categories, key = { it.id }) { category ->
                        CategoryRow(category, uiState.canWrite, onEvent)
                    }
                }
            }
        }
    }

    uiState.form?.let { form ->
        AppDialog(
            title = stringResource(if (form.editing == null) R.string.m2_cat_add else R.string.m2_cat_edit),
            icon = Icons.Default.Category,
            onDismiss = { onEvent(CategoriesUiEvent.OnDismissDialog) },
            confirmLabel = stringResource(R.string.common_save),
            dismissLabel = stringResource(R.string.m1_btn_cancel),
            onConfirm = { onEvent(CategoriesUiEvent.OnSubmitForm) },
            loading = uiState.isSubmitting
        ) {
            AppTextField(
                value = form.name,
                onValueChange = { onEvent(CategoriesUiEvent.OnNameChanged(it)) },
                label = stringResource(R.string.m2_cat_name),
                error = form.nameError,
                capitalization = KeyboardCapitalization.Sentences,
                maxLength = 255
            )
            AppTextField(
                value = form.description,
                onValueChange = { onEvent(CategoriesUiEvent.OnDescriptionChanged(it)) },
                label = stringResource(R.string.m2_cat_description),
                helper = stringResource(R.string.m1_field_optional),
                imeAction = ImeAction.Done,
                onImeAction = { onEvent(CategoriesUiEvent.OnSubmitForm) },
                maxLength = 500
            )
        }
    }

    uiState.deleting?.let { target ->
        AppDialog(
            title = stringResource(R.string.m2_cat_delete_title),
            icon = Icons.Default.Delete,
            destructive = true,
            onDismiss = { onEvent(CategoriesUiEvent.OnDismissDialog) },
            confirmLabel = stringResource(R.string.m1_btn_delete),
            dismissLabel = stringResource(R.string.m1_btn_cancel),
            onConfirm = { onEvent(CategoriesUiEvent.OnConfirmDelete) },
            loading = uiState.isSubmitting
        ) {
            DialogMessage(stringResource(R.string.m2_cat_delete_message, target.name))
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.products.combo

import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.products.combo.components.ComboRowCard
import com.pos.tax.reconciliation.ui.feature.products.components.ProductCard
import kotlinx.coroutines.launch

@Composable
fun ComboEditorScreen(
    viewModel: ComboEditorViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onSaved: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ComboEditorUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                ComboEditorUiEffect.Saved -> onSaved()
            }
        }
    }
    ComboEditorContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComboEditorContent(
    uiState: ComboEditorUiState,
    onEvent: (ComboEditorUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.m2_combo_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m1_back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                !uiState.canWrite -> EmptyState(Icons.Default.Lock, stringResource(R.string.m2_no_access))
                uiState.isLoading -> LoadingState()
                uiState.loadError != null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(ComboEditorUiEvent.OnRetryLoad) }
                )
                else -> Column(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            uiState.comboName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            stringResource(R.string.m2_combo_summary, uiState.rows.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (uiState.rows.isEmpty()) {
                            EmptyState(Icons.Default.Inventory2, stringResource(R.string.m2_combo_empty))
                        } else {
                            LazyColumn(
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(uiState.rows, key = { it.productId }) { row ->
                                    ComboRowCard(row, onEvent, enabled = !uiState.isSaving)
                                }
                            }
                        }
                    }
                    AppBottomActionBar {
                        OutlinedButton(
                            onClick = { onEvent(ComboEditorUiEvent.OnOpenPicker) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Add, null)
                            Text(stringResource(R.string.m2_combo_add_component))
                        }
                        AppPrimaryButton(
                            text = stringResource(R.string.m2_combo_save),
                            onClick = { onEvent(ComboEditorUiEvent.OnSave) },
                            loading = uiState.isSaving
                        )
                    }
                }
            }
        }
    }

    if (uiState.pickerOpen) {
        AppDialog(
            title = stringResource(R.string.m2_combo_pick_title),
            icon = Icons.Default.Search,
            onDismiss = { onEvent(ComboEditorUiEvent.OnClosePicker) },
            confirmLabel = stringResource(R.string.m1_lock_close),
            onConfirm = { onEvent(ComboEditorUiEvent.OnClosePicker) }
        ) {
            AppTextField(
                value = uiState.pickerQuery,
                onValueChange = { onEvent(ComboEditorUiEvent.OnPickerQueryChanged(it)) },
                label = stringResource(R.string.m2_search_hint),
                leadingIcon = Icons.Default.Search,
                imeAction = ImeAction.Search,
                maxLength = 100
            )
            if (uiState.pickerLoading) {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.height(24.dp), strokeWidth = 2.dp)
                }
            }
            if (uiState.pickerQuery.isNotBlank() && !uiState.pickerLoading && uiState.pickerResults.isEmpty()) {
                Text(
                    stringResource(R.string.m2_combo_pick_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            uiState.pickerResults.forEach { product ->
                ProductCard(product = product, onClick = { onEvent(ComboEditorUiEvent.OnPickProduct(product)) })
            }
        }
    }
}

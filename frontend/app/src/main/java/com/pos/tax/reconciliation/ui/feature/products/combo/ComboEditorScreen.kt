package com.pos.tax.reconciliation.ui.feature.products.combo

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import com.pos.tax.reconciliation.ui.feature.products.combo.components.ComboHeaderCard
import com.pos.tax.reconciliation.ui.feature.products.combo.components.ComboPickerSheet
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.products.combo.components.ComboRowCard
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
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        drawBehindStatusBar = true,
        topBar = {
            AppHero { AppHeroTopBar(title = stringResource(R.string.m2_combo_title), onBack = onNavigateBack) }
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
                    ComboHeaderCard(
                        name = uiState.comboName,
                        componentCount = uiState.rows.size,
                        modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 8.dp)
                    )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (uiState.rows.isEmpty()) {
                            EmptyState(
                                icon = Icons.Default.Layers,
                                title = stringResource(R.string.m2_combo_empty),
                                message = stringResource(R.string.ux_combo_empty_hint)
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(uiState.rows, key = { it.productId }) { row ->
                                    ComboRowCard(row, onEvent, enabled = !uiState.isSaving)
                                }
                                item(key = "add-component") {
                                    AddComponentButton(enabled = !uiState.isSaving) { onEvent(ComboEditorUiEvent.OnOpenPicker) }
                                }
                            }
                        }
                    }
                    if (uiState.rows.isEmpty()) {
                        AddComponentButton(
                            enabled = !uiState.isSaving,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        ) { onEvent(ComboEditorUiEvent.OnOpenPicker) }
                    }
                    AppBottomActionBar {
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
        ComboPickerSheet(uiState, onEvent)
    }
}

/** Nút viền nét đứt "Thêm thành phần" theo thiết kế; mở bảng chọn sản phẩm như nút cũ. */
@Composable
private fun AddComponentButton(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val dash = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
            .drawBehind {
                drawRoundRect(
                    color = dash,
                    cornerRadius = CornerRadius(16.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                )
            }
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.m2_combo_add_component),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

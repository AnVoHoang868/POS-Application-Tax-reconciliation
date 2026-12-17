package com.pos.tax.reconciliation.ui.feature.stockcount.form

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.stockcount.form.components.CountLineEditorSheet
import com.pos.tax.reconciliation.ui.feature.stockcount.form.components.DiscardChangesDialog
import com.pos.tax.reconciliation.ui.feature.stockcount.form.components.RemoveCountLineDialog
import com.pos.tax.reconciliation.ui.feature.stockcount.form.components.StockCountFormBody
import com.pos.tax.reconciliation.ui.feature.stockcount.form.components.StockCountProductPickerSheet
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.common.asText

/** Giao diện thuần của form kiểm kê: không giữ trạng thái nghiệp vụ, mọi thao tác đi qua [onEvent]. */
@Composable
internal fun StockCountFormContent(
    state: StockCountFormUiState,
    isOnline: Boolean,
    snackbarHostState: SnackbarHostState,
    onEvent: (StockCountFormUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onScanBarcode: () -> Unit
) {
    var showDiscard by rememberSaveable { mutableStateOf(false) }
    val requestBack: () -> Unit = {
        if (state.isDirty && !state.isSaving) showDiscard = true else onNavigateBack()
    }
    // Nút Back của hệ thống đi qua cùng bước xác nhận như nút trên đầu trang.
    BackHandler(enabled = state.isDirty || state.isSaving) {
        if (!state.isSaving) showDiscard = true
    }

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        drawBehindStatusBar = true,
        topBar = {
            Column {
                AppHero {
                    AppHeroTopBar(
                        title = stringResource(
                            if (state.isEditing) R.string.stockcount_form_title_edit else R.string.stockcount_form_title_create
                        ),
                        onBack = requestBack
                    )
                }
                if (!isOnline) OfflineBanner(stringResource(R.string.stockcount_offline_banner))
            }
        },
        bottomBar = {
            if (state.canWrite && !state.isLoading && state.loadError == null) {
                AppBottomActionBar {
                    if (state.lines.isEmpty() && !state.isSaving) {
                        Text(
                            text = stringResource(R.string.stockcount_form_save_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                        )
                    }
                    AppPrimaryButton(
                        text = stringResource(
                            if (state.isEditing) R.string.stockcount_form_save_edit else R.string.stockcount_form_save_create
                        ),
                        onClick = { onEvent(StockCountFormUiEvent.OnSaveClick) },
                        enabled = state.canSave && isOnline,
                        loading = state.isSaving
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val loadError = state.loadError
            when {
                !state.canWrite -> ErrorState(
                    message = stringResource(R.string.stockcount_error_no_permission),
                    retryLabel = stringResource(R.string.m1_back),
                    onRetry = onNavigateBack
                )
                state.isLoading -> LoadingState()
                loadError != null -> {
                    // Lỗi cục bộ (phiếu không còn là nháp, không có quyền) thì thử lại vô ích: chỉ cho quay lại.
                    val isLocal = loadError is FieldError.Res
                    ErrorState(
                        message = loadError.asText().orEmpty(),
                        retryLabel = stringResource(if (isLocal) R.string.m1_back else R.string.stockcount_retry),
                        onRetry = { if (isLocal) onNavigateBack() else onEvent(StockCountFormUiEvent.OnRetryLoad) }
                    )
                }
                else -> StockCountFormBody(state, onEvent, onScanBarcode)
            }
        }
    }

    when (val sheet = state.sheet) {
        StockCountFormSheet.None -> Unit
        StockCountFormSheet.ProductPicker -> StockCountProductPickerSheet(
            countedProductIds = state.lines.mapTo(HashSet()) { it.productId },
            onDismiss = { onEvent(StockCountFormUiEvent.OnSheetDismiss) },
            onPick = { onEvent(StockCountFormUiEvent.OnProductPicked(it)) },
            onScan = {
                onEvent(StockCountFormUiEvent.OnSheetDismiss)
                onScanBarcode()
            }
        )
        is StockCountFormSheet.Editor -> CountLineEditorSheet(
            editor = sheet.editor,
            onBatchSelected = { onEvent(StockCountFormUiEvent.OnEditorBatchSelected(it)) },
            onNewBatchToggled = { onEvent(StockCountFormUiEvent.OnEditorNewBatchToggled(it)) },
            onNewBatchCodeChanged = { onEvent(StockCountFormUiEvent.OnEditorNewBatchCodeChanged(it)) },
            onNewBatchExpiryPicked = { onEvent(StockCountFormUiEvent.OnEditorNewBatchExpiryPicked(it)) },
            onQuantityChanged = { onEvent(StockCountFormUiEvent.OnEditorQuantityChanged(it)) },
            onBatchesRetry = { onEvent(StockCountFormUiEvent.OnEditorBatchesRetry) },
            onConfirm = { onEvent(StockCountFormUiEvent.OnEditorConfirm) },
            onDismiss = { onEvent(StockCountFormUiEvent.OnSheetDismiss) }
        )
    }

    state.pendingRemoveKey?.let { key ->
        state.lines.firstOrNull { it.key == key }?.let { line ->
            RemoveCountLineDialog(
                productName = line.productName,
                onConfirm = { onEvent(StockCountFormUiEvent.OnConfirmRemoveLine) },
                onDismiss = { onEvent(StockCountFormUiEvent.OnDismissRemoveLine) }
            )
        }
    }

    if (showDiscard) {
        DiscardChangesDialog(
            onDiscard = {
                showDiscard = false
                onNavigateBack()
            },
            onKeepEditing = { showDiscard = false }
        )
    }
}

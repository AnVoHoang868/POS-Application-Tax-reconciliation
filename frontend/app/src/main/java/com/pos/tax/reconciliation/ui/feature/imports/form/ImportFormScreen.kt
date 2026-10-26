package com.pos.tax.reconciliation.ui.feature.imports.form

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.pos.tax.reconciliation.ui.feature.imports.form.components.ImportExitDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.asText
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.imports.form.components.ImportLinesBlock
import com.pos.tax.reconciliation.ui.feature.imports.form.components.ImportOptionsBlock
import com.pos.tax.reconciliation.ui.feature.imports.form.components.ImportPaymentBlock
import com.pos.tax.reconciliation.ui.feature.imports.form.components.ImportRemoveLineDialog
import com.pos.tax.reconciliation.ui.feature.imports.form.components.ImportReviewDialog
import com.pos.tax.reconciliation.ui.feature.imports.form.components.ImportSupplierBlock
import com.pos.tax.reconciliation.ui.feature.imports.form.components.ImportTotalBar
import com.pos.tax.reconciliation.ui.feature.imports.form.picker.LineEditorSheet
import com.pos.tax.reconciliation.ui.feature.imports.form.picker.ProductPickerSheet
import com.pos.tax.reconciliation.ui.feature.imports.form.picker.QuickAddProductSheet
import com.pos.tax.reconciliation.ui.feature.imports.form.picker.SupplierPickerSheet
import kotlinx.coroutines.launch

/** Khóa savedStateHandle: mã nhà cung cấp vừa thêm từ màn thêm nhà cung cấp. */
const val KEY_NEW_SUPPLIER_ID = "new_supplier_id"

/** Lập phiếu nhập kho: một màn cuộn gồm Nhà cung cấp, Hàng nhập, Thanh toán; lưu qua bước xem lại. */
@Composable
fun ImportFormScreen(
    viewModel: ImportFormViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onAddSupplier: () -> Unit,
    onScanBarcode: () -> Unit = {},
    newSupplierId: String? = null,
    onNewSupplierConsumed: () -> Unit = {},
    scannedBarcode: String? = null,
    onScannedConsumed: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Kết quả từ màn khác: nhà cung cấp vừa thêm, mã vạch vừa quét.
    LaunchedEffect(newSupplierId) {
        newSupplierId?.let {
            viewModel.onEvent(ImportFormUiEvent.OnSupplierCreated(it))
            onNewSupplierConsumed()
        }
    }
    LaunchedEffect(scannedBarcode) {
        scannedBarcode?.let {
            viewModel.onEvent(ImportFormUiEvent.OnBarcodeScanned(it))
            onScannedConsumed()
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            val message = when (effect) {
                is ImportFormUiEffect.ShowToast -> effect.message
                is ImportFormUiEffect.ShowMessageRes -> context.getString(effect.resId)
                // Lưu xong: quay về danh sách, phiếu mới nằm đầu danh sách.
                is ImportFormUiEffect.Saved -> {
                    onNavigateBack()
                    null
                }
            }
            if (message != null) {
                snackbarHostState.currentSnackbarData?.dismiss()
                launch { snackbarHostState.showSnackbar(message) }
            }
        }
    }

    ImportFormContent(uiState, viewModel::onEvent, onNavigateBack, onAddSupplier, onScanBarcode, snackbarHostState)
}

@Composable
private fun ImportFormContent(
    uiState: ImportFormUiState,
    onEvent: (ImportFormUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onAddSupplier: () -> Unit,
    onScanBarcode: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    var showExitConfirm by rememberSaveable { mutableStateOf(false) }
    val requestBack: () -> Unit = {
        if (uiState.hasUnsavedChanges && !uiState.isSaving) showExitConfirm = true else onNavigateBack()
    }
    // Nút quay lại của hệ thống và nút trên đầu trang cùng đi qua bước xác nhận khi phiếu đang soạn dở.
    BackHandler(enabled = uiState.canWrite && (uiState.hasUnsavedChanges || uiState.isSaving)) {
        if (!uiState.isSaving) showExitConfirm = true
    }
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        drawBehindStatusBar = true,
        topBar = {
            AppHero { AppHeroTopBar(title = stringResource(R.string.m3i_form_title), onBack = requestBack) }
        },
        bottomBar = {
            if (uiState.canWrite) {
                ImportTotalBar(
                    total = uiState.totalAmount,
                    enabled = uiState.canReview,
                    onReview = { onEvent(ImportFormUiEvent.OnReviewClick) }
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (!uiState.canWrite) {
                ErrorState(
                    message = stringResource(R.string.m3_supplier_no_permission),
                    retryLabel = stringResource(R.string.m1_back),
                    onRetry = onNavigateBack
                )
            } else {
                FormBody(uiState, onEvent)
            }
        }
    }

    FormSheets(uiState, onEvent, onAddSupplier, onScanBarcode)

    if (showExitConfirm) {
        ImportExitDialog(
            onConfirmExit = {
                showExitConfirm = false
                onNavigateBack()
            },
            onStay = { showExitConfirm = false }
        )
    }

    if (uiState.showReview) {
        ImportReviewDialog(
            state = uiState,
            onConfirm = { onEvent(ImportFormUiEvent.OnConfirmSave) },
            onDismiss = { onEvent(ImportFormUiEvent.OnDismissReview) }
        )
    }
    uiState.confirmRemoveKey?.let { key ->
        uiState.lines.firstOrNull { it.key == key }?.let { line ->
            ImportRemoveLineDialog(
                productName = line.productName,
                onConfirm = { onEvent(ImportFormUiEvent.OnConfirmRemoveLine) },
                onDismiss = { onEvent(ImportFormUiEvent.OnDismissRemoveLine) }
            )
        }
    }
}

@Composable
private fun FormBody(uiState: ImportFormUiState, onEvent: (ImportFormUiEvent) -> Unit) {
    val enabled = !uiState.isSaving
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ImportSupplierBlock(
            supplier = uiState.supplier,
            error = uiState.supplierError.asText(),
            enabled = enabled,
            onClick = { onEvent(ImportFormUiEvent.OnSupplierClick) },
            modifier = Modifier.entrance()
        )
        ImportLinesBlock(
            lines = uiState.lines,
            enabled = enabled,
            onAdd = { onEvent(ImportFormUiEvent.OnAddLineClick) },
            onEdit = { onEvent(ImportFormUiEvent.OnEditLine(it)) },
            modifier = Modifier.entrance(delayMillis = 40),
            lineError = uiState.lineError
        )
        if (uiState.lines.isNotEmpty()) {
            ImportPaymentBlock(uiState, onEvent, Modifier.entrance(delayMillis = 80))
        }
        ImportOptionsBlock(uiState, onEvent, Modifier.entrance(delayMillis = 120))
    }
}

@Composable
private fun FormSheets(
    uiState: ImportFormUiState,
    onEvent: (ImportFormUiEvent) -> Unit,
    onAddSupplier: () -> Unit,
    onScanBarcode: () -> Unit
) {
    when (val sheet = uiState.sheet) {
        ImportFormSheet.None -> Unit
        ImportFormSheet.Supplier -> SupplierPickerSheet(
            onDismiss = { onEvent(ImportFormUiEvent.OnSheetDismiss) },
            onPick = { onEvent(ImportFormUiEvent.OnSupplierPicked(it)) },
            onAddSupplier = {
                onEvent(ImportFormUiEvent.OnSheetDismiss)
                onAddSupplier()
            },
            selectedId = uiState.supplier?.id
        )
        ImportFormSheet.Product -> ProductPickerSheet(
            onDismiss = { onEvent(ImportFormUiEvent.OnSheetDismiss) },
            onPick = { onEvent(ImportFormUiEvent.OnProductPicked(it)) },
            onQuickAdd = if (uiState.canQuickAdd) ({ onEvent(ImportFormUiEvent.OnQuickAddClick) }) else null,
            onScan = {
                onEvent(ImportFormUiEvent.OnSheetDismiss)
                onScanBarcode()
            }
        )
        ImportFormSheet.QuickAdd -> QuickAddProductSheet(
            onDismiss = { onEvent(ImportFormUiEvent.OnSheetDismiss) },
            onCreated = { onEvent(ImportFormUiEvent.OnQuickAddCreated(it)) }
        )
        is ImportFormSheet.Line -> LineEditorSheet(
            draft = sheet.draft,
            isEdit = sheet.isEdit,
            otherLines = uiState.lines.filter { it.key != sheet.draft.key },
            onDismiss = { onEvent(ImportFormUiEvent.OnSheetDismiss) },
            onConfirm = { onEvent(ImportFormUiEvent.OnLineConfirmed(it)) },
            onRemove = { onEvent(ImportFormUiEvent.OnRemoveLineClick(sheet.draft.key)) }
        )
    }
}

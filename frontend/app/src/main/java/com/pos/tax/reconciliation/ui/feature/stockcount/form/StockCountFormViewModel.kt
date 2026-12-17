package com.pos.tax.reconciliation.ui.feature.stockcount.form

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType
import com.pos.tax.reconciliation.domain.model.stockcount.CountLineParams
import com.pos.tax.reconciliation.domain.model.stockcount.CreateAdjustmentParams
import com.pos.tax.reconciliation.domain.model.stockcount.LineKey
import com.pos.tax.reconciliation.domain.model.stockcount.NewBatchParams
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.pos.tax.reconciliation.domain.model.stockcount.UpdateAdjustmentParams
import com.pos.tax.reconciliation.domain.usecase.product.GetBatchesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductByBarcodeUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.CreateStockAdjustmentUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.GetStockAdjustmentUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.UpdateStockAdjustmentUseCase
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportDates
import com.pos.tax.reconciliation.ui.feature.stockcount.ARG_ADJUSTMENT_ID
import com.pos.tax.reconciliation.ui.feature.stockcount.stockCountMessageRes
import com.pos.tax.reconciliation.ui.common.FieldError
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val KEY_CREATE_ID = "stockcount_create_id"
private const val REASON_MAX = 500

/**
 * Lập hoặc sửa phiếu kiểm kê nháp. Đếm mù: form không bao giờ đọc tồn hệ thống.
 * Lập mới dùng id UUIDv7 giữ trong SavedStateHandle nên gửi lại không tạo trùng phiếu.
 */
@HiltViewModel
class StockCountFormViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val tokenManager: TokenManager,
    private val getAdjustment: GetStockAdjustmentUseCase,
    private val createAdjustment: CreateStockAdjustmentUseCase,
    private val updateAdjustment: UpdateStockAdjustmentUseCase,
    private val getProductByBarcode: GetProductByBarcodeUseCase,
    private val getBatches: GetBatchesUseCase
) : ViewModel() {

    private val editingId: String? = savedStateHandle.get<String>(ARG_ADJUSTMENT_ID)?.takeIf { it.isNotBlank() }
    private val canCount get() = permissionChecker.has(Permissions.STOCK_COUNT)
    private val canApprove get() = permissionChecker.has(Permissions.STOCK_ADJUST_APPROVE)

    private var createId: String = savedStateHandle.get<String>(KEY_CREATE_ID)
        ?: UuidV7.generate().also { savedStateHandle[KEY_CREATE_ID] = it }

    /** Phiếu lúc mở sửa: dùng để tính phần khác biệt gửi lên (chỉ gửi dòng đổi/thêm và dòng bỏ). */
    private var originalReason: String = ""
    private var originalLines: List<CountLineDraft> = emptyList()
    private var batchJob: Job? = null

    private val _uiState = MutableStateFlow(
        StockCountFormUiState(
            editingId = editingId,
            isLoading = editingId != null,
            canWrite = if (editingId == null) canCount else (canCount || canApprove)
        )
    )
    val uiState: StateFlow<StockCountFormUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<StockCountFormUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        if (editingId != null) loadDraft(editingId)
        permissionChecker.bindTo(viewModelScope, _uiState) {
            copy(canWrite = if (editingId == null) canCount else (canCount || canApprove))
        }
    }

    fun onEvent(event: StockCountFormUiEvent) {
        when (event) {
            StockCountFormUiEvent.OnRetryLoad -> editingId?.let { loadDraft(it) }
            is StockCountFormUiEvent.OnTypeSelected ->
                if (editingId == null) change { state ->
                    // Lô mới chỉ có ở phiếu tồn đầu kỳ: đổi sang đếm định kỳ thì bỏ các dòng đó.
                    val lines = if (event.type == AdjustmentType.COUNT) {
                        state.lines.filter { it.newBatchExpiry == null }
                    } else {
                        state.lines
                    }
                    state.copy(type = event.type, lines = lines)
                }
            is StockCountFormUiEvent.OnReasonChanged -> change { it.copy(reason = event.value.take(REASON_MAX)) }
            StockCountFormUiEvent.OnAddProductClick -> setSheet(StockCountFormSheet.ProductPicker)
            StockCountFormUiEvent.OnSheetDismiss -> {
                batchJob?.cancel()
                setSheet(StockCountFormSheet.None)
            }
            is StockCountFormUiEvent.OnProductPicked -> openEditorFor(event.product)
            is StockCountFormUiEvent.OnBarcodeScanned -> openProductByBarcode(event.code)
            is StockCountFormUiEvent.OnEditLine -> openEditorForLine(event.key)
            is StockCountFormUiEvent.OnEditorBatchSelected -> selectBatch(event.batchId)
            is StockCountFormUiEvent.OnEditorNewBatchToggled -> updateEditor {
                it.copy(
                    isNewBatch = event.enabled && it.allowNewBatch,
                    selectedBatchId = if (event.enabled) null else it.selectedBatchId
                )
            }
            is StockCountFormUiEvent.OnEditorNewBatchCodeChanged -> updateEditor {
                it.copy(newBatchCode = event.value.take(NewBatchRules.CODE_MAX_LENGTH))
            }
            is StockCountFormUiEvent.OnEditorNewBatchExpiryPicked -> updateEditor {
                it.copy(newBatchExpiryMillis = event.pickerMillis)
            }
            is StockCountFormUiEvent.OnEditorQuantityChanged -> updateEditor {
                it.copy(quantityText = CountQuantityRules.sanitize(event.value).take(CountQuantityRules.MAX_INPUT_LENGTH))
            }
            StockCountFormUiEvent.OnEditorBatchesRetry -> retryBatches()
            StockCountFormUiEvent.OnEditorConfirm -> confirmEditor()
            is StockCountFormUiEvent.OnRemoveLineClick -> _uiState.update { it.copy(pendingRemoveKey = event.key) }
            StockCountFormUiEvent.OnConfirmRemoveLine -> removePendingLine()
            StockCountFormUiEvent.OnDismissRemoveLine -> _uiState.update { it.copy(pendingRemoveKey = null) }
            StockCountFormUiEvent.OnSaveClick -> save()
        }
    }

    // ---- Tải phiếu nháp để sửa

    private fun loadDraft(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getAdjustment(id)) {
                is AppResult.Success -> applyLoaded(result.data)
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, loadError = FieldError.Text(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun applyLoaded(adjustment: StockAdjustment) {
        val userId = tokenManager.getUserId()
        val isCreator = userId != null && userId == adjustment.summary.createdBy
        when {
            !adjustment.isDraft -> _uiState.update {
                it.copy(isLoading = false, loadError = FieldError.Res(R.string.stockcount_error_edit_not_allowed))
            }
            !(canApprove || isCreator) -> _uiState.update {
                it.copy(isLoading = false, loadError = FieldError.Res(R.string.stockcount_error_edit_forbidden))
            }
            else -> {
                val lines = adjustment.lines.sortedBy { it.lineNo }.map { line ->
                    CountLineDraft(
                        productId = line.productId,
                        productName = line.productName,
                        sku = line.sku,
                        unit = null,
                        // Phiếu đã lưu không mang cờ theo dõi hạn dùng: dòng có lô thì là hàng theo lô.
                        trackExpiry = line.batchId != null,
                        batchId = line.batchId,
                        batchCode = line.batchCode,
                        quantity = line.actualQuantity,
                        countedAt = line.countedAt
                    )
                }
                originalLines = lines
                originalReason = adjustment.summary.reason.orEmpty()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadError = null,
                        type = adjustment.summary.adjustmentType,
                        reason = originalReason,
                        lines = lines,
                        isDirty = false
                    )
                }
            }
        }
    }

    // ---- Thêm / sửa dòng đếm

    private fun openEditorFor(product: Product) {
        if (product.productType != ProductType.GOODS || !product.isInventoryTracked) {
            sendRes(R.string.stockcount_error_not_tracked)
            return
        }
        batchJob?.cancel()
        val base = CountLineEditor(
            productId = product.id,
            productName = product.name,
            sku = product.sku,
            unit = product.unit,
            trackExpiry = product.trackExpiry,
            imageUrl = product.primaryImageUrl,
            isEdit = false,
            allowNewBatch = product.trackExpiry && _uiState.value.type == AdjustmentType.OPENING_BALANCE
        )
        if (!product.trackExpiry) {
            val existing = _uiState.value.lines.firstOrNull { it.productId == product.id && it.batchId == null }
            setSheet(
                StockCountFormSheet.Editor(
                    base.copy(
                        isEdit = existing != null,
                        quantityText = existing?.quantity?.toDisplayString().orEmpty()
                    )
                )
            )
        } else {
            setSheet(StockCountFormSheet.Editor(base.copy(isLoadingBatches = true)))
            loadBatches(product.id)
        }
    }

    private fun openEditorForLine(key: LineKey) {
        val line = _uiState.value.lines.firstOrNull { it.key == key } ?: return
        batchJob?.cancel()
        val batches = if (line.batchId != null) {
            listOf(CountBatchChoice(line.batchId, line.batchCode.orEmpty(), null))
        } else {
            emptyList()
        }
        setSheet(
            StockCountFormSheet.Editor(
                CountLineEditor(
                    productId = line.productId,
                    productName = line.productName,
                    sku = line.sku,
                    unit = line.unit,
                    trackExpiry = line.trackExpiry,
                    imageUrl = line.imageUrl,
                    isEdit = true,
                    batches = batches,
                    selectedBatchId = line.batchId,
                    quantityText = line.quantity.toDisplayString(),
                    allowNewBatch = line.trackExpiry && _uiState.value.type == AdjustmentType.OPENING_BALANCE,
                    isNewBatch = line.newBatchExpiry != null,
                    newBatchCode = if (line.newBatchExpiry != null) line.batchCode.orEmpty() else "",
                    newBatchExpiryMillis = line.newBatchExpiry?.let(ImportDates::fromIsoDate)
                )
            )
        )
    }

    /** Mã vạch quét được: hàng kiểm kê được thì mở thẳng bảng nhập số đếm, không thấy thì về bảng chọn sản phẩm. */
    private fun openProductByBarcode(code: String) {
        viewModelScope.launch {
            when (val result = getProductByBarcode(code)) {
                is AppResult.Success -> openEditorFor(result.data)
                is AppResult.Failure -> {
                    val notFound = result.error.let { it is AppError.Api && it.httpStatus == 404 }
                    if (notFound) {
                        setSheet(StockCountFormSheet.ProductPicker)
                        sendRes(R.string.stockcount_error_barcode_not_found)
                    } else {
                        _uiEffect.send(StockCountFormUiEffect.ShowMessage(result.error.displayMessage))
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadBatches(productId: String) {
        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            updateEditor { it.copy(isLoadingBatches = true, batchLoadError = null) }
            when (val result = getBatches(productId)) {
                is AppResult.Success -> updateEditor { editor ->
                    val choices = result.data.map { CountBatchChoice(it.id, it.batchCode, it.expiryDate) }
                    editor.copy(
                        isLoadingBatches = false,
                        batches = choices,
                        isNewBatch = editor.isNewBatch || (editor.allowNewBatch && choices.isEmpty())
                    )
                }
                is AppResult.Failure -> updateEditor {
                    it.copy(isLoadingBatches = false, batchLoadError = result.error.displayMessage)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun retryBatches() {
        val editor = (_uiState.value.sheet as? StockCountFormSheet.Editor)?.editor ?: return
        loadBatches(editor.productId)
    }

    /** Chọn lô; nếu lô này đã có dòng thì điền sẵn số đã đếm để cập nhật thay vì tạo dòng thứ hai. */
    private fun selectBatch(batchId: String) {
        val lines = _uiState.value.lines
        updateEditor { editor ->
            val existing = lines.firstOrNull { it.productId == editor.productId && it.batchId == batchId }
            editor.copy(
                selectedBatchId = batchId,
                isNewBatch = false,
                isEdit = existing != null,
                quantityText = if (editor.quantityText.isBlank() && existing != null) {
                    existing.quantity.toDisplayString()
                } else {
                    editor.quantityText
                }
            )
        }
    }

    private fun confirmEditor() {
        val editor = (_uiState.value.sheet as? StockCountFormSheet.Editor)?.editor ?: return
        val quantity = (editor.quantityResult as? CountQuantityResult.Valid)?.value ?: return
        if (editor.needsBatchChoice) return
        val batch = editor.batches.firstOrNull { it.id == editor.selectedBatchId }
        val createsBatch = editor.newBatchValid
        val draft = CountLineDraft(
            productId = editor.productId,
            productName = editor.productName,
            sku = editor.sku,
            unit = editor.unit,
            trackExpiry = editor.trackExpiry,
            batchId = if (createsBatch) null else editor.selectedBatchId,
            batchCode = if (createsBatch) editor.newBatchCode.trim() else batch?.code,
            quantity = quantity,
            countedAt = IsoDate.fromMillis(System.currentTimeMillis()),
            imageUrl = editor.imageUrl,
            newBatchExpiry = if (createsBatch) editor.newBatchExpiryIso else null
        )
        val current = _uiState.value.lines
        val index = current.indexOfFirst { it.key == draft.key }
        val merged = if (index >= 0) current.toMutableList().also { it[index] = draft } else current + draft
        change { it.copy(lines = merged, sheet = StockCountFormSheet.None) }
        if (index >= 0 && !editor.isEdit) sendRes(R.string.stockcount_editor_replaced)
    }

    private fun removePendingLine() {
        val key = _uiState.value.pendingRemoveKey ?: return
        change { state -> state.copy(lines = state.lines.filterNot { it.key == key }, pendingRemoveKey = null) }
    }

    // ---- Lưu

    private fun save() {
        val state = _uiState.value
        if (!state.canSave) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            when (val result = submit(state)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSaving = false, isDirty = false) }
                    _uiEffect.send(StockCountFormUiEffect.Saved(result.data))
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    // Máy chủ từ chối hẳn (4xx) thì chưa có phiếu nào được tạo: lần gửi sau dùng id mới.
                    val error = result.error
                    if (editingId == null && error is AppError.Api && error.httpStatus in 400..499) rotateCreateId()
                    val res = error.stockCountMessageRes()
                    _uiEffect.send(
                        if (res != null) StockCountFormUiEffect.ShowMessageRes(res)
                        else StockCountFormUiEffect.ShowMessage(error.displayMessage)
                    )
                }
                AppResult.Loading -> _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    /** Trả về id phiếu đã lưu. */
    private suspend fun submit(state: StockCountFormUiState): AppResult<String> {
        val reason = state.reason.trim().takeIf { it.isNotEmpty() }
        val id = editingId
        if (id == null) {
            val params = CreateAdjustmentParams(
                id = createId,
                type = state.type,
                reason = reason,
                lines = state.lines.map { it.toParams() }
            )
            return createAdjustment(params).map { it.id }
        }
        val diff = diffOf(state, reason) ?: return AppResult.Success(id)
        return updateAdjustment(id, diff).map { it.id }
    }

    /** Chỉ gửi dòng thêm hoặc đổi số đếm và dòng bỏ đi; null nếu không có gì khác phiếu gốc. */
    private fun diffOf(state: StockCountFormUiState, reason: String?): UpdateAdjustmentParams? {
        val originalByKey = originalLines.associateBy { it.key }
        val currentKeys = state.lines.map { it.key }.toSet()
        val changed = state.lines.filter { line ->
            originalByKey[line.key]?.quantity?.compareTo(line.quantity) != 0
        }
        val removed = originalLines.map { it.key }.filter { it !in currentKeys }
        val reasonChanged = reason != null && reason != originalReason.trim()
        if (changed.isEmpty() && removed.isEmpty() && !reasonChanged) return null
        return UpdateAdjustmentParams(
            reason = reason,
            lines = changed.map { it.toParams() },
            removeLines = removed
        )
    }

    private fun CountLineDraft.toParams() = CountLineParams(
        productId = productId,
        batchId = batchId,
        actualQuantity = quantity,
        countedAt = countedAt,
        newBatch = newBatchExpiry?.let { NewBatchParams(batchCode.orEmpty(), it) }
    )

    private fun rotateCreateId() {
        createId = UuidV7.generate()
        savedStateHandle[KEY_CREATE_ID] = createId
    }

    // ---- Tiện ích trạng thái

    private fun setSheet(sheet: StockCountFormSheet) = _uiState.update { it.copy(sheet = sheet) }

    /** Đổi nội dung phiếu: đánh dấu có thay đổi chưa lưu. */
    private fun change(transform: (StockCountFormUiState) -> StockCountFormUiState) {
        _uiState.update { transform(it).copy(isDirty = true) }
    }

    private fun updateEditor(transform: (CountLineEditor) -> CountLineEditor) {
        _uiState.update { state ->
            val sheet = state.sheet as? StockCountFormSheet.Editor ?: return@update state
            state.copy(sheet = sheet.copy(editor = transform(sheet.editor)))
        }
    }

    private fun sendRes(resId: Int) {
        _uiEffect.trySend(StockCountFormUiEffect.ShowMessageRes(resId))
    }
}

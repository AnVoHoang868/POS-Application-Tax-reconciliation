package com.pos.tax.reconciliation.ui.feature.imports.form

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportDateOnly
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.importreceipt.CreateImportReceiptParams
import com.pos.tax.reconciliation.domain.usecase.importreceipt.GetImportPaymentAccountsUseCase
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.importreceipt.CreateImportReceiptUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductByBarcodeUseCase
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSupplierUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_MAX_LINES
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_MONEY_MAX_DIGITS
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_NOTE_MAX_LENGTH
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ImportFormViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getAccounts: GetImportPaymentAccountsUseCase,
    private val createReceipt: CreateImportReceiptUseCase,
    private val getSupplier: GetSupplierUseCase,
    private val getProductByBarcode: GetProductByBarcodeUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ImportFormUiState(
            canWrite = permissionChecker.has(Permissions.IMPORT_CREATE),
            canQuickAdd = permissionChecker.has(Permissions.PRODUCT_WRITE)
        )
    )
    val uiState: StateFlow<ImportFormUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.IMPORT_CREATE), canQuickAdd = permissionChecker.has(Permissions.PRODUCT_WRITE)) }
    }

    private val _uiEffect = Channel<ImportFormUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    /**
     * Mã phiếu do app sinh: gửi lại cùng mã và cùng nội dung thì máy chủ trả phiếu cũ (không nhập hai lần).
     * Sau một lần gửi thất bại, nội dung đổi thì phải đổi mã, nếu không máy chủ báo trùng mã khác nội dung.
     */
    private var receiptId: String = UuidV7.generate()
    private var needsNewId = false
    private var lineSeq = 0

    init {
        loadAccounts()
    }

    fun onEvent(event: ImportFormUiEvent) {
        when (event) {
            is ImportFormUiEvent.OnSupplierCreated -> selectCreatedSupplier(event.supplierId)
            is ImportFormUiEvent.OnBarcodeScanned -> openProductByBarcode(event.code)
            ImportFormUiEvent.OnSupplierClick -> openSheet(ImportFormSheet.Supplier)
            is ImportFormUiEvent.OnSupplierPicked -> change {
                it.copy(supplier = event.supplier, supplierError = null, sheet = ImportFormSheet.None)
            }

            ImportFormUiEvent.OnAddLineClick -> {
                if (_uiState.value.lines.size >= IMPORT_MAX_LINES) toast(R.string.m3i_err_max_lines)
                else openSheet(ImportFormSheet.Product)
            }
            is ImportFormUiEvent.OnProductPicked -> openSheet(
                ImportFormSheet.Line(ImportFormLine.fromProduct(nextKey(), event.product), isEdit = false)
            )
            ImportFormUiEvent.OnQuickAddClick -> if (_uiState.value.canQuickAdd) openSheet(ImportFormSheet.QuickAdd)
            is ImportFormUiEvent.OnQuickAddCreated -> openSheet(
                ImportFormSheet.Line(ImportFormLine.fromProduct(nextKey(), event.product), isEdit = false)
            )
            is ImportFormUiEvent.OnEditLine -> _uiState.value.lines.firstOrNull { it.key == event.key }?.let {
                openSheet(ImportFormSheet.Line(it, isEdit = true))
            }
            is ImportFormUiEvent.OnLineConfirmed -> confirmLine(event.line)
            is ImportFormUiEvent.OnRemoveLineClick ->
                _uiState.update { it.copy(sheet = ImportFormSheet.None, confirmRemoveKey = event.key) }
            ImportFormUiEvent.OnConfirmRemoveLine -> {
                val key = _uiState.value.confirmRemoveKey
                change { s -> normalizePay(s.copy(lines = s.lines.filterNot { it.key == key }, confirmRemoveKey = null)) }
            }
            ImportFormUiEvent.OnDismissRemoveLine -> _uiState.update { it.copy(confirmRemoveKey = null) }
            ImportFormUiEvent.OnSheetDismiss -> _uiState.update { it.copy(sheet = ImportFormSheet.None) }

            is ImportFormUiEvent.OnPayModeSelected -> change { it.copy(payMode = event.mode, accountError = null) }
            is ImportFormUiEvent.OnPaidChanged -> change {
                val digits = event.value.filter { c -> c.isDigit() }.trimStart('0').take(IMPORT_MONEY_MAX_DIGITS)
                it.copy(payMode = PayMode.CUSTOM, customPaid = digits, accountError = null)
            }
            is ImportFormUiEvent.OnAccountSelected -> change { it.copy(accountId = event.accountId, accountError = null) }
            is ImportFormUiEvent.OnDueDatePicked -> change {
                it.copy(
                    dueDateMillis = event.pickerMillis,
                    dueDateError = if (ImportDates.isBeforeToday(event.pickerMillis)) FieldError.Res(R.string.m3i_err_due_past) else null
                )
            }
            ImportFormUiEvent.OnDueDateCleared -> change { it.copy(dueDateMillis = null, dueDateError = null) }
            is ImportFormUiEvent.OnImportDatePicked -> change {
                it.copy(importDateMillis = event.pickerMillis, importDateError = importDateErrorOf(event.pickerMillis))
            }
            ImportFormUiEvent.OnImportDateCleared -> change { it.copy(importDateMillis = null, importDateError = null) }
            is ImportFormUiEvent.OnNoteChanged -> change { it.copy(note = event.value.take(IMPORT_NOTE_MAX_LENGTH)) }
            ImportFormUiEvent.OnToggleOptions -> _uiState.update { it.copy(optionsExpanded = !it.optionsExpanded) }

            ImportFormUiEvent.OnReviewClick -> review()
            ImportFormUiEvent.OnDismissReview -> if (!_uiState.value.isSaving) _uiState.update { it.copy(showReview = false) }
            ImportFormUiEvent.OnConfirmSave -> save()
            ImportFormUiEvent.OnRetryAccounts -> loadAccounts()
        }
    }

    /** Nhà cung cấp vừa tạo từ bảng chọn: chọn luôn để người dùng khỏi mở lại bảng và tìm. */
    private fun selectCreatedSupplier(supplierId: String) {
        viewModelScope.launch {
            when (val result = getSupplier(supplierId)) {
                is AppResult.Success -> change {
                    it.copy(supplier = result.data.supplier, supplierError = null, sheet = ImportFormSheet.None)
                }
                is AppResult.Failure -> _uiEffect.send(ImportFormUiEffect.ShowToast(result.error.displayMessage))
                AppResult.Loading -> Unit
            }
        }
    }

    /** Mã vạch quét được: hàng hóa thì mở thẳng bảng nhập số lượng và giá, không thấy thì quay lại bảng chọn. */
    private fun openProductByBarcode(code: String) {
        viewModelScope.launch {
            when (val result = getProductByBarcode(code)) {
                is AppResult.Success -> {
                    val product = result.data
                    if (product.productType == ProductType.GOODS) {
                        openSheet(ImportFormSheet.Line(ImportFormLine.fromProduct(nextKey(), product), isEdit = false))
                    } else {
                        toast(R.string.m3i_err_scan_not_goods)
                    }
                }
                is AppResult.Failure -> {
                    val notFound = result.error.apiCode == "PRODUCT_NOT_FOUND" ||
                        (result.error as? AppError.Api)?.httpStatus == 404
                    if (notFound) {
                        openSheet(ImportFormSheet.Product)
                        toast(R.string.m3i_err_scan_not_found)
                    } else {
                        _uiEffect.send(ImportFormUiEffect.ShowToast(result.error.displayMessage))
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun nextKey(): String = "line-${++lineSeq}"

    private fun openSheet(sheet: ImportFormSheet) = _uiState.update { it.copy(sheet = sheet) }

    /** Đổi nội dung phiếu: nếu lần gửi trước đã thất bại thì đổi mã phiếu. */
    private fun change(transform: (ImportFormUiState) -> ImportFormUiState) {
        if (needsNewId) {
            receiptId = UuidV7.generate()
            needsNewId = false
        }
        _uiState.update { transform(it).copy(lineError = null) }
    }

    private fun toast(@androidx.annotation.StringRes resId: Int) {
        _uiEffect.trySend(ImportFormUiEffect.ShowMessageRes(resId))
    }

    private fun importDateErrorOf(pickerMillis: Long): FieldError? = when {
        ImportDates.isAfterToday(pickerMillis) -> FieldError.Res(R.string.m3i_err_import_future)
        ImportDates.isTooOld(pickerMillis) -> FieldError.Res(R.string.m3i_err_import_old)
        else -> null
    }

    private fun confirmLine(line: ImportFormLine) {
        // Cùng sản phẩm, cùng số lô thì hạn dùng phải giống nhau: chặn sớm thay vì để máy chủ từ chối lúc lưu.
        val others = _uiState.value.lines.filter { it.key != line.key }
        if (ImportLineRules.batchConflict(others, line.productId, line.batchCode, line.expiryDate) != null) {
            toast(R.string.m3i_err_batch_conflict)
            return
        }
        change { s ->
            val exists = s.lines.any { it.key == line.key }
            val lines = if (exists) s.lines.map { if (it.key == line.key) line else it } else s.lines + line
            normalizePay(s.copy(lines = lines, sheet = ImportFormSheet.None))
        }
    }

    /** Khi hết hàng thì không còn gì để trả: về chế độ "chưa trả". Trả tùy chọn vượt tổng thì giữ nguyên để báo lỗi. */
    private fun normalizePay(state: ImportFormUiState): ImportFormUiState =
        if (state.lines.isEmpty()) state.copy(payMode = PayMode.NONE, customPaid = "") else state

    private fun loadAccounts() {
        viewModelScope.launch {
            when (val result = getAccounts()) {
                is AppResult.Success -> _uiState.update { s ->
                    val active = result.data.filter { it.status == AccountStatus.ACTIVE }
                    val keep = s.accountId?.takeIf { id -> active.any { it.id == id } }
                    s.copy(
                        accounts = active,
                        accountId = keep ?: (active.firstOrNull { it.isDefault } ?: active.firstOrNull())?.id
                    )
                }
                is AppResult.Failure -> _uiEffect.send(ImportFormUiEffect.ShowToast(result.error.displayMessage))
                AppResult.Loading -> Unit
            }
        }
    }

    private fun review() {
        val state = _uiState.value
        if (!state.canReview) return
        _uiState.update { it.copy(showReview = true) }
    }

    private fun buildParams(state: ImportFormUiState): CreateImportReceiptParams {
        val paid = state.paidAmount
        val today = ImportDates.todayPickerMillis()
        val importTime = state.importDateMillis?.takeIf { it != today }?.let { IsoDate.endOfPickedDay(it) }
        return CreateImportReceiptParams(
            id = receiptId,
            supplierId = requireNotNull(state.supplier).id,
            importTime = importTime,
            lines = state.lines.map { it.toParams() },
            paidAmount = paid,
            accountId = state.accountId?.takeIf { paid > 0 },
            dueDate = state.dueDateMillis?.takeIf { state.debtAmount > 0 }?.let { ImportDates.toIsoDate(it) },
            note = state.note.trim().ifBlank { null }
        )
    }

    private fun save() {
        val state = _uiState.value
        if (state.isSaving || !state.canReview) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            when (val result = createReceipt(buildParams(state))) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSaving = false, showReview = false) }
                    _uiEffect.send(ImportFormUiEffect.Saved(result.data.receiptCode))
                }
                is AppResult.Failure -> {
                    needsNewId = true
                    handleFailure(result.error)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun handleFailure(error: AppError) {
        when (error.apiCode) {
            "ACCOUNT_BALANCE_INSUFFICIENT" -> _uiState.update {
                it.copy(isSaving = false, showReview = false, accountError = FieldError.Res(R.string.m9_import_err_balance))
            }
            "SUPPLIER_INACTIVE" -> _uiState.update {
                it.copy(isSaving = false, showReview = false, supplierError = FieldError.Text(error.displayMessage))
            }
            "IMPORT_BATCH_REQUIRED", "IMPORT_BATCH_EXPIRY_MISMATCH", "IMPORT_LINE_INVALID_PRODUCT" -> showLineFailure(error)
            else -> {
                _uiState.update { it.copy(isSaving = false, showReview = false) }
                _uiEffect.send(ImportFormUiEffect.ShowToast(error.displayMessage))
            }
        }
    }

    /** Lỗi theo dòng: tô đỏ đúng dòng (theo line_no máy chủ trả, bắt đầu từ 1) kèm lý do cụ thể. */
    private suspend fun showLineFailure(error: AppError) {
        val details = (error as? AppError.Api)?.details
        val lineNo = (details?.get("line_no") as? Number)?.toInt()
        val line = lineNo?.let { _uiState.value.lines.getOrNull(it - 1) }
        if (lineNo == null || line == null) {
            _uiState.update { it.copy(isSaving = false, showReview = false) }
            _uiEffect.send(ImportFormUiEffect.ShowToast(error.displayMessage))
            return
        }
        val lineError = when (error.apiCode) {
            "IMPORT_BATCH_REQUIRED" -> ImportLineError(line.key, R.string.m3i_line_err_batch_required, listOf(lineNo, line.productName))
            "IMPORT_BATCH_EXPIRY_MISMATCH" -> {
                val existing = (details?.get("existing_expiry_date") as? String)?.let { formatImportDateOnly(it) }.orEmpty()
                if (existing.isEmpty()) {
                    ImportLineError(line.key, R.string.m3i_line_err_mismatch_plain, listOf(lineNo, line.productName))
                } else {
                    ImportLineError(
                        line.key, R.string.m3i_line_err_mismatch,
                        listOf(lineNo, line.productName, line.batchCode.orEmpty(), existing)
                    )
                }
            }
            else -> ImportLineError(line.key, R.string.m3i_line_err_invalid_product, listOf(lineNo, line.productName))
        }
        _uiState.update { it.copy(isSaving = false, showReview = false, lineError = lineError) }
        _uiEffect.send(ImportFormUiEffect.ShowMessageRes(R.string.m3i_err_line_toast))
    }
}

package com.pos.tax.reconciliation.ui.feature.cashbook.categories

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.TextInput
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.usecase.cashbook.CreateExpenseCategoryUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.UpdateExpenseCategoryUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_CREATE_TYPE
import com.pos.tax.reconciliation.ui.feature.cashbook.loadErrorRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M9-S5: danh mục thu chi. Không có xóa danh mục (chỉ "Ngừng dùng"). Không seed danh mục (D-6): rỗng thì có CTA.
 * Mở với `createType` (từ form lập phiếu) thì mở sẵn bảng thêm đúng loại và trả id danh mục vừa tạo về form.
 */
@HiltViewModel
class ExpenseCategoriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getCategories: GetExpenseCategoriesUseCase,
    private val createCategory: CreateExpenseCategoryUseCase,
    private val updateCategory: UpdateExpenseCategoryUseCase
) : ViewModel() {

    /** Có giá trị khi mở từ nút "Tạo danh mục" của form lập phiếu. */
    private val createType: ExpenseType? =
        savedStateHandle.get<String>(ARG_CREATE_TYPE)?.takeIf { it.isNotBlank() }?.let { ExpenseType.fromCode(it) }

    private val _uiState = MutableStateFlow(
        ExpenseCategoriesUiState(
            type = createType ?: ExpenseType.EXPENSE,
            isReadOnly = permissionChecker.subscriptionReadOnly.value,
            canManage = permissionChecker.canManageCategories(),
            sheet = createType?.takeIf { permissionChecker.canManageCategories() }?.let { CategorySheetState(type = it) }
        )
    )
    val uiState: StateFlow<ExpenseCategoriesUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ExpenseCategoriesUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            permissionChecker.subscriptionReadOnly.collect { ro -> _uiState.update { it.copy(isReadOnly = ro) } }
        }
        viewModelScope.launch {
            combine(permissionChecker.permissions, permissionChecker.canManageExpenseCategories) { _, _ -> permissionChecker.canManageCategories() }
                .distinctUntilChanged()
                .collect { manage -> _uiState.update { it.copy(canManage = manage, sheet = if (manage) it.sheet else null) } }
        }
        load(showSpinner = true)
    }

    fun onEvent(event: ExpenseCategoriesUiEvent) {
        when (event) {
            ExpenseCategoriesUiEvent.OnRetry -> load(showSpinner = true)
            is ExpenseCategoriesUiEvent.OnTypeSelected -> {
                _uiState.update { it.copy(type = event.type) }
                load(showSpinner = true)
            }
            is ExpenseCategoriesUiEvent.OnStatusSelected -> {
                _uiState.update { it.copy(status = event.status) }
                load(showSpinner = true)
            }
            is ExpenseCategoriesUiEvent.OnAddClicked -> if (_uiState.value.writeEnabled) {
                _uiState.update { it.copy(sheet = CategorySheetState(type = event.type ?: it.type)) }
            }
            is ExpenseCategoriesUiEvent.OnItemClicked -> if (_uiState.value.canManage) _uiState.update {
                it.copy(
                    sheet = CategorySheetState(
                        editing = event.category, type = event.category.type,
                        name = event.category.name, isTaxDeductible = event.category.isTaxDeductible
                    )
                )
            }
            ExpenseCategoriesUiEvent.OnSheetDismiss -> _uiState.update {
                if (it.sheet?.isSaving == true) it else it.copy(sheet = null)
            }
            is ExpenseCategoriesUiEvent.OnSheetTypeChanged -> updateSheet {
                if (it.isEdit) it else it.copy(type = event.type, isTaxDeductible = false)
            }
            is ExpenseCategoriesUiEvent.OnNameChanged -> updateSheet {
                it.copy(name = TextInput.sanitizeSingleLine(event.raw, MAX_NAME), nameError = null, errorRes = null)
            }
            is ExpenseCategoriesUiEvent.OnTaxChanged -> updateSheet {
                if (it.type == ExpenseType.EXPENSE) it.copy(isTaxDeductible = event.value, errorRes = null) else it
            }
            ExpenseCategoriesUiEvent.OnSave -> save()
            ExpenseCategoriesUiEvent.OnDeactivateClicked -> {
                val editing = _uiState.value.sheet?.editing
                if (editing != null && editing.isActive && _uiState.value.writeEnabled) {
                    _uiState.update { it.copy(deactivating = editing, deactivateErrorRes = null) }
                }
            }
            ExpenseCategoriesUiEvent.OnDeactivateConfirm -> deactivate()
            ExpenseCategoriesUiEvent.OnDeactivateDismiss -> _uiState.update {
                if (it.isDeactivating) it else it.copy(deactivating = null, deactivateErrorRes = null)
            }
            ExpenseCategoriesUiEvent.OnReactivate -> reactivate()
            is ExpenseCategoriesUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }

    private fun updateSheet(transform: (CategorySheetState) -> CategorySheetState) {
        _uiState.update { state ->
            val sheet = state.sheet ?: return@update state
            if (sheet.isSaving) state else state.copy(sheet = transform(sheet))
        }
    }

    private fun load(showSpinner: Boolean) {
        loadJob?.cancel()
        val state = _uiState.value
        loadJob = viewModelScope.launch {
            _uiState.update {
                if (showSpinner) it.copy(isLoading = true, loadErrorRes = null, items = emptyList())
                else it.copy(loadErrorRes = null)
            }
            when (val result = getCategories(state.type, state.status)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, items = result.data) }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, loadErrorRes = result.error.loadErrorRes(R.string.m9_cat_load_error))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun save() {
        val state = _uiState.value
        val sheet = state.sheet ?: return
        // Chống bấm đúp và chỉ đọc/mất mạng: ViewModel tự chặn.
        if (sheet.isSaving || !state.writeEnabled) return
        val name = TextInput.normalizeForSubmit(sheet.name)
        if (name == null) {
            _uiState.update { it.copy(sheet = sheet.copy(nameError = R.string.m9_cat_name_err_required)) }
            return
        }
        if (!sheet.hasChanges) return
        _uiState.update { it.copy(sheet = sheet.copy(isSaving = true, nameError = null, errorRes = null)) }
        viewModelScope.launch {
            val editing = sheet.editing
            val result = if (editing == null) {
                createCategory(name, sheet.type, sheet.type == ExpenseType.EXPENSE && sheet.isTaxDeductible)
            } else {
                updateCategory(
                    id = editing.id,
                    name = name.takeIf { it != editing.name },
                    isTaxDeductible = sheet.isTaxDeductible.takeIf {
                        editing.type == ExpenseType.EXPENSE && it != editing.isTaxDeductible
                    }
                )
            }
            when (result) {
                is AppResult.Success -> onSaved(result.data, isCreate = editing == null)
                is AppResult.Failure -> onSaveFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onSaved(category: ExpenseCategory, isCreate: Boolean) {
        _uiState.update { it.copy(sheet = null) }
        if (isCreate && createType != null) {
            _uiEffect.send(ExpenseCategoriesUiEffect.ReturnCreated(category.id))
            return
        }
        if (isCreate) {
            _uiEffect.send(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_added_ok, category.name))
            // Danh mục mới hiện ở đầu danh sách: chuyển sang mục "Đang dùng" của loại vừa tạo rồi tải lại.
            _uiState.update { it.copy(type = category.type, status = ExpenseCategoryStatus.ACTIVE) }
        } else {
            _uiEffect.send(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_saved_ok))
        }
        load(showSpinner = false)
    }

    private suspend fun onSaveFailure(error: AppError) {
        fun inSheet(block: (CategorySheetState) -> CategorySheetState) =
            _uiState.update { state ->
                val sheet = state.sheet ?: return@update state
                state.copy(sheet = block(sheet.copy(isSaving = false)))
            }
        when {
            error is AppError.Network || error is AppError.Unknown ->
                inSheet { it.copy(errorRes = R.string.m9_cat_err_network) }
            else -> when (error.apiCode) {
                CashbookErrorCode.CATEGORY_NAME_USED -> {
                    inSheet { it.copy(nameError = R.string.m9_cat_name_err_duplicate) }
                    load(showSpinner = false)
                }
                CashbookErrorCode.VALIDATION_FAILED -> inSheet { it.copy(nameError = R.string.m9_cat_name_err_required) }
                CashbookErrorCode.NOT_FOUND -> {
                    _uiState.update { it.copy(sheet = null) }
                    _uiEffect.send(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_not_found))
                    load(showSpinner = false)
                }
                CashbookErrorCode.PERMISSION_DENIED -> {
                    _uiState.update { it.copy(sheet = null) }
                    _uiEffect.send(ExpenseCategoriesUiEffect.Close)
                }
                CashbookErrorCode.SUBSCRIPTION_READ_ONLY -> {
                    permissionChecker.setSubscriptionReadOnly(true)
                    inSheet { it }
                }
                else -> inSheet { it.copy(errorRes = R.string.m9_cat_err_generic) }
            }
        }
    }

    private fun deactivate() {
        val state = _uiState.value
        val target = state.deactivating ?: return
        if (state.isDeactivating || !state.writeEnabled) return
        _uiState.update { it.copy(isDeactivating = true, deactivateErrorRes = null) }
        viewModelScope.launch {
            when (val result = updateCategory(id = target.id, status = ExpenseCategoryStatus.INACTIVE)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isDeactivating = false, deactivating = null, sheet = null) }
                    _uiEffect.send(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_deactivated_ok, target.name))
                    load(showSpinner = false)
                }
                is AppResult.Failure -> {
                    val res = when {
                        result.error is AppError.Network || result.error is AppError.Unknown -> R.string.m9_cat_err_network
                        result.error.apiCode == CashbookErrorCode.NOT_FOUND -> R.string.m9_cat_not_found
                        else -> R.string.m9_cat_err_generic
                    }
                    if (result.error.apiCode == CashbookErrorCode.SUBSCRIPTION_READ_ONLY) {
                        permissionChecker.setSubscriptionReadOnly(true)
                    }
                    _uiState.update { it.copy(isDeactivating = false, deactivateErrorRes = res) }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun reactivate() {
        val state = _uiState.value
        val sheet = state.sheet ?: return
        val target = sheet.editing ?: return
        if (target.isActive || sheet.isSaving || !state.writeEnabled) return
        _uiState.update { it.copy(sheet = sheet.copy(isSaving = true, errorRes = null)) }
        viewModelScope.launch {
            when (val result = updateCategory(id = target.id, status = ExpenseCategoryStatus.ACTIVE)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(sheet = null) }
                    _uiEffect.send(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_reactivated_ok, target.name))
                    load(showSpinner = false)
                }
                is AppResult.Failure -> onSaveFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val MAX_NAME = 255
    }
}

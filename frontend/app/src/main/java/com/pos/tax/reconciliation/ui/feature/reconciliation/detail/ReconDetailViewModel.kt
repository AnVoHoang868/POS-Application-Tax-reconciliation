package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDetailUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ResolveReconUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconErrorMapper
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconFailure
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M10-S3 chi tiết một giao dịch và xử lý sai lệch (resolve).
 *
 * - Nút hành động CHỈ dựng theo `allowed_actions` máy chủ trả; chọn hành động ngoài danh sách bị bỏ qua.
 * - Mọi hành động bắt buộc lý do 5..500 ký tự sau khi cắt (kiểm cả phía máy khách) và hộp xác nhận.
 * - Resolve KHÔNG bao giờ tự gửi lại (BR-M10-20): sau lỗi mạng chỉ "Kiểm tra lại" bằng GET.
 * - Lựa chọn của người dùng (hành động, khoản, danh mục, lý do) giữ qua xoay màn hình và thu hồi tiến trình.
 * - Không ghi tên đối tác, nội dung hay lý do vào log.
 */
@HiltViewModel
class ReconDetailViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getDetail: GetReconDetailUseCase,
    private val resolveRecon: ResolveReconUseCase,
    private val getCategories: GetExpenseCategoriesUseCase
) : ViewModel() {

    private val reconId: String = savedStateHandle.get<String>(ARG_RECON_ID).orEmpty()

    private val _uiState = MutableStateFlow(
        ReconDetailUiState(
            permissionsLoaded = permissionChecker.loaded.value,
            canUse = permissionChecker.has(Permissions.RECONCILIATION_MANAGE),
            isReadOnly = permissionChecker.subscriptionReadOnly.value,
            canCreateCategory = permissionChecker.canManageCategories(),
            selectedAction = ResolveAction.fromCode(savedStateHandle.get<String>(KEY_ACTION)),
            selectedPaymentId = savedStateHandle.get<String>(KEY_PAYMENT),
            selectedCategoryId = savedStateHandle.get<String>(KEY_CATEGORY),
            note = savedStateHandle.get<String>(KEY_NOTE).orEmpty()
        )
    )
    val uiState: StateFlow<ReconDetailUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReconDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var resolveJob: Job? = null
    private var loadRequested = false

    init {
        viewModelScope.launch {
            combine(
                permissionChecker.loaded,
                permissionChecker.permissions,
                permissionChecker.subscriptionReadOnly,
                permissionChecker.canManageExpenseCategories
            ) { loaded, perms, readOnly, _ -> Triple(loaded, perms, readOnly) }
                .collect { (loaded, perms, readOnly) ->
                    _uiState.update {
                        it.copy(
                            permissionsLoaded = loaded,
                            canUse = Permissions.RECONCILIATION_MANAGE in perms,
                            isReadOnly = readOnly,
                            canCreateCategory = permissionChecker.canManageCategories()
                        )
                    }
                    val s = _uiState.value
                    // Không có quyền thì không gọi API; có quyền thì tải chi tiết một lần.
                    if (loaded && s.canUse && !loadRequested) {
                        loadRequested = true
                        load()
                    }
                }
        }
    }

    fun onEvent(event: ReconDetailUiEvent) {
        when (event) {
            ReconDetailUiEvent.OnRetry -> load()
            is ReconDetailUiEvent.OnActionSelected -> selectAction(event.action)
            is ReconDetailUiEvent.OnSuggestionSelected -> {
                val s = _uiState.value
                if (s.submitting || s.detail?.suggestions?.none { it.paymentId == event.paymentId } != false) return
                _uiState.update { it.copy(selectedPaymentId = event.paymentId, suggestionIssue = null, blockFailure = null) }
                savedStateHandle[KEY_PAYMENT] = event.paymentId
            }
            ReconDetailUiEvent.OnCategoryFieldClicked -> {
                if (_uiState.value.submitting) return
                _uiState.update { it.copy(categorySheetOpen = true) }
                if (_uiState.value.categoriesLoad != CategoriesLoad.LOADED) loadCategories()
            }
            is ReconDetailUiEvent.OnCategorySelected -> {
                _uiState.update { it.copy(selectedCategoryId = event.categoryId, categorySheetOpen = false, categoryIssue = null, blockFailure = null) }
                savedStateHandle[KEY_CATEGORY] = event.categoryId
            }
            ReconDetailUiEvent.OnDismissCategorySheet -> _uiState.update { it.copy(categorySheetOpen = false) }
            ReconDetailUiEvent.OnRetryCategories -> loadCategories()
            is ReconDetailUiEvent.OnCategoryCreated -> {
                _uiState.update { it.copy(selectedCategoryId = event.categoryId, categoryIssue = null) }
                savedStateHandle[KEY_CATEGORY] = event.categoryId
                loadCategories()
            }
            ReconDetailUiEvent.OnCreateCategoryClicked -> {
                val s = _uiState.value
                if (s.canCreateCategory && s.isOnline && !s.isReadOnly) emit(ReconDetailUiEffect.OpenCreateCategory)
            }
            is ReconDetailUiEvent.OnNoteChanged -> {
                if (_uiState.value.submitting) return
                val text = NoteRules.sanitize(event.text)
                _uiState.update { it.copy(note = text, noteServerError = false, blockFailure = null) }
                savedStateHandle[KEY_NOTE] = text
            }
            ReconDetailUiEvent.OnNoteFocusLost -> _uiState.update { it.copy(noteTouched = true) }
            ReconDetailUiEvent.OnResolveClicked -> onResolveClicked()
            ReconDetailUiEvent.OnConfirmDismissed -> if (!_uiState.value.submitting) _uiState.update { it.copy(confirmOpen = false) }
            ReconDetailUiEvent.OnConfirmed -> submit()
            ReconDetailUiEvent.OnRecheck -> recheck()
            ReconDetailUiEvent.OnBackClicked -> {
                val s = _uiState.value
                when {
                    s.submitting -> Unit
                    s.hasUnsavedChanges -> _uiState.update { it.copy(discardPromptOpen = true) }
                    else -> emit(ReconDetailUiEffect.NavigateBack)
                }
            }
            ReconDetailUiEvent.OnDiscardConfirmed -> {
                _uiState.update { it.copy(discardPromptOpen = false) }
                clearDraft()
                emit(ReconDetailUiEffect.NavigateBack)
            }
            ReconDetailUiEvent.OnDiscardDismissed -> _uiState.update { it.copy(discardPromptOpen = false) }
            is ReconDetailUiEvent.OnOpenInvoice -> emit(ReconDetailUiEffect.OpenInvoice(event.invoiceId))
            is ReconDetailUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }

    // ---------------------------------------------------------------- tải chi tiết

    private fun load() {
        val s = _uiState.value
        if (!s.canUse || reconId.isEmpty()) return
        loadJob?.cancel()
        _uiState.update { it.copy(load = DetailLoad.LOADING, loadIssue = null) }
        loadJob = viewModelScope.launch { applyLoad(getDetail(reconId), fromRecheck = false) }
    }

    private suspend fun applyLoad(result: AppResult<ReconDetail>, fromRecheck: Boolean) {
        when (result) {
            is AppResult.Success -> onDetailLoaded(result.data)
            is AppResult.Failure -> {
                val failure = ReconErrorMapper.map(result.error)
                when (failure.issue) {
                    ReconIssue.NOT_FOUND -> _uiState.update { it.copy(load = DetailLoad.NOT_FOUND, rechecking = false) }
                    ReconIssue.ENTITLEMENT_REQUIRED ->
                        _uiState.update { it.copy(planUnsupported = true, rechecking = false) }
                    ReconIssue.PERMISSION_DENIED -> {
                        _uiState.update { it.copy(rechecking = false) }
                        _uiEffect.send(ReconDetailUiEffect.NavigateBack)
                    }
                    else ->
                        if (fromRecheck) {
                            // Vẫn chưa kiểm tra được: giữ trạng thái "chưa rõ" để người dùng thử lại, báo nhẹ.
                            _uiState.update { it.copy(rechecking = false) }
                            _uiEffect.send(ReconDetailUiEffect.ShowMessage(R.string.recon_err_network))
                        } else {
                            _uiState.update { it.copy(load = DetailLoad.ERROR, loadIssue = failure.issue) }
                        }
                }
            }
            AppResult.Loading -> Unit
        }
    }

    /** Có chi tiết mới: bỏ các lựa chọn không còn hợp lệ (hành động, khoản) vì kết quả có thể đã đổi. */
    private fun onDetailLoaded(detail: ReconDetail) {
        _uiState.update { s ->
            val handled = detail.isHandled
            val action = s.selectedAction?.takeIf { !handled && it in detail.allowedActions }
            val payment = s.selectedPaymentId?.takeIf { action == ResolveAction.MATCH_TO_PAYMENT && detail.suggestions.any { sg -> sg.paymentId == it } }
            val category = s.selectedCategoryId.takeIf { action == ResolveAction.RECORD_OTHER_INCOME }
            s.copy(
                load = DetailLoad.LOADED,
                loadIssue = null,
                planUnsupported = false,
                detail = detail,
                selectedAction = action,
                selectedPaymentId = payment,
                selectedCategoryId = category,
                note = if (handled) "" else s.note,
                rechecking = false
            )
        }
        persistDraft()
        if (_uiState.value.selectedAction == ResolveAction.RECORD_OTHER_INCOME && _uiState.value.categoriesLoad == CategoriesLoad.IDLE) {
            loadCategories()
        }
    }

    // ---------------------------------------------------------------- chọn hành động

    private fun selectAction(action: ResolveAction) {
        val s = _uiState.value
        if (s.submitting || s.isHandled || action !in s.actions) return
        _uiState.update {
            it.copy(
                selectedAction = action,
                // Mỗi hành động chỉ giữ dữ liệu của chính nó (backend cấm trường thừa).
                selectedPaymentId = it.selectedPaymentId.takeIf { action == ResolveAction.MATCH_TO_PAYMENT },
                selectedCategoryId = it.selectedCategoryId.takeIf { action == ResolveAction.RECORD_OTHER_INCOME },
                blockFailure = null,
                suggestionIssue = null,
                categoryIssue = null,
                noteServerError = false
            )
        }
        persistDraft()
        if (action == ResolveAction.RECORD_OTHER_INCOME && _uiState.value.categoriesLoad != CategoriesLoad.LOADED) loadCategories()
        emit(ReconDetailUiEffect.FocusNote)
    }

    private fun loadCategories() {
        _uiState.update { it.copy(categoriesLoad = CategoriesLoad.LOADING) }
        viewModelScope.launch {
            when (val result = getCategories(ExpenseType.OTHER_INCOME, ExpenseCategoryStatus.ACTIVE)) {
                is AppResult.Success -> _uiState.update { s ->
                    val options = result.data.filter { it.isActive && it.type == ExpenseType.OTHER_INCOME }
                        .map { IncomeCategoryOption(it.id, it.name) }
                    s.copy(
                        categories = options,
                        categoriesLoad = CategoriesLoad.LOADED,
                        // Danh mục đã chọn nhưng nay ngừng dùng hoặc bị xóa: bỏ chọn.
                        selectedCategoryId = s.selectedCategoryId?.takeIf { id -> options.any { o -> o.id == id } }
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(categoriesLoad = CategoriesLoad.ERROR) }
                AppResult.Loading -> Unit
            }
        }
    }

    // ---------------------------------------------------------------- xử lý

    private fun onResolveClicked() {
        val s = _uiState.value
        if (s.submitting) return
        if (!s.canResolve) {
            // Nút mờ nhưng vẫn có thể được gọi (đọc màn hình): hiện lỗi lý do nếu đó là điều còn thiếu.
            _uiState.update { it.copy(noteTouched = true) }
            return
        }
        _uiState.update { it.copy(confirmOpen = true, blockFailure = null) }
    }

    /** Gửi đúng một lần. Bỏ qua khi đang gửi (không chỉ khóa nút): hai cú chạm liên tiếp ra một yêu cầu. */
    private fun submit() {
        if (resolveJob?.isActive == true) return
        val s = _uiState.value
        if (!s.confirmOpen || !s.canResolve) return
        val action = s.selectedAction ?: return
        val params = ResolveParams(
            action = action,
            paymentId = s.selectedPaymentId.takeIf { action == ResolveAction.MATCH_TO_PAYMENT },
            categoryId = s.selectedCategoryId.takeIf { action == ResolveAction.RECORD_OTHER_INCOME },
            note = NoteRules.normalized(s.note)
        )
        _uiState.update { it.copy(submitting = true) }
        resolveJob = viewModelScope.launch {
            when (val result = resolveRecon(reconId, params)) {
                is AppResult.Success -> onResolved(result.data)
                is AppResult.Failure -> onResolveFailure(ReconErrorMapper.map(result.error, isWrite = true))
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onResolved(detail: ReconDetail) {
        clearDraft()
        _uiState.update {
            it.copy(
                submitting = false, confirmOpen = false, detail = detail, load = DetailLoad.LOADED,
                selectedAction = null, selectedPaymentId = null, selectedCategoryId = null, note = "", noteTouched = false,
                blockFailure = null, suggestionIssue = null, categoryIssue = null, noteServerError = false,
                unknownOutcome = false
            )
        }
        _uiEffect.send(ReconDetailUiEffect.ShowMessage(R.string.recon_det_resolved_ok))
    }

    /**
     * Lỗi resolve theo mã (thiết kế 5.4). Hộp xác nhận luôn đóng; lỗi hiện đúng chỗ, không bằng Snackbar khi hộp còn mở.
     * Không bao giờ gửi lại tự động.
     */
    private suspend fun onResolveFailure(failure: ReconFailure) {
        _uiState.update { it.copy(submitting = false, confirmOpen = false) }
        when (failure.issue) {
            ReconIssue.VALIDATION_NOTE ->
                _uiState.update { it.copy(noteServerError = true, noteTouched = true) }
            ReconIssue.VALIDATION_PAYMENT, ReconIssue.PAYMENT_NOT_PENDING, ReconIssue.PAYMENT_ACCOUNT_MISMATCH -> {
                _uiState.update { it.copy(selectedPaymentId = null, suggestionIssue = failure.issue) }
                savedStateHandle.remove<String>(KEY_PAYMENT)
                // Khoản đã đổi trạng thái: làm mới để gợi ý phản ánh đúng.
                if (failure.issue == ReconIssue.PAYMENT_NOT_PENDING) refreshDetail()
            }
            ReconIssue.VALIDATION_CATEGORY, ReconIssue.CATEGORY_INACTIVE -> {
                _uiState.update { it.copy(selectedCategoryId = null, categoryIssue = failure.issue) }
                savedStateHandle.remove<String>(KEY_CATEGORY)
                loadCategories()
            }
            ReconIssue.ALREADY_RESOLVED -> {
                // Có người xử lý trước: làm mới để thấy "ĐÃ XỬ LÝ" và hành động đã chọn lần trước.
                clearDraft()
                _uiState.update { it.copy(selectedAction = null, selectedPaymentId = null, selectedCategoryId = null, note = "") }
                _uiEffect.send(ReconDetailUiEffect.ShowMessage(R.string.recon_err_already_resolved))
                refreshDetail()
            }
            ReconIssue.NOT_ALLOWED, ReconIssue.AMOUNT_MISMATCH, ReconIssue.INVOICE_NOT_PENDING, ReconIssue.STATE_CHANGED -> {
                // Kết quả có thể đã đổi (hoặc khoản vừa được xử lý ở nơi khác): bỏ hành động đã chọn, hiện lý do ở đầu màn và làm mới chi tiết.
                _uiState.update { it.copy(blockFailure = failure, selectedAction = null, selectedPaymentId = null, selectedCategoryId = null) }
                persistDraft()
                refreshDetail()
            }
            ReconIssue.NOT_FOUND -> {
                // Khoản hoặc danh mục không còn (hoặc chính giao dịch): làm mới để biết.
                _uiState.update { it.copy(blockFailure = failure) }
                refreshDetail()
            }
            ReconIssue.LOCK_TIMEOUT, ReconIssue.RATE_LIMITED, ReconIssue.GENERIC, ReconIssue.NETWORK, ReconIssue.TIMEOUT ->
                // Tranh chấp khóa hoặc 503 OPERATION_TIMEOUT: máy chủ đã rollback, chưa ghi gì; giữ nguyên lựa chọn để bấm lại.
                _uiState.update { it.copy(blockFailure = failure) }
            ReconIssue.ENTITLEMENT_REQUIRED -> _uiState.update { it.copy(planUnsupported = true) }
            ReconIssue.SUBSCRIPTION_READ_ONLY -> {
                permissionChecker.setSubscriptionReadOnly(true)
                _uiState.update { it.copy(isReadOnly = true) }
            }
            ReconIssue.PERMISSION_DENIED -> _uiEffect.send(ReconDetailUiEffect.NavigateBack)
            ReconIssue.UNKNOWN_OUTCOME -> _uiState.update { it.copy(unknownOutcome = true) }
            ReconIssue.VALIDATION_OTHER -> _uiState.update { it.copy(blockFailure = ReconFailure(ReconIssue.VALIDATION_OTHER)) }
        }
    }

    /** GET lại chi tiết sau lỗi: giữ nguyên màn đang hiện, chỉ thay dữ liệu khi có phản hồi. */
    private fun refreshDetail() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            when (val result = getDetail(reconId)) {
                is AppResult.Success -> onDetailLoaded(result.data)
                is AppResult.Failure -> {
                    if (ReconErrorMapper.map(result.error).issue == ReconIssue.NOT_FOUND) {
                        _uiState.update { it.copy(load = DetailLoad.NOT_FOUND) }
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /**
     * "Kiểm tra lại" sau khi mất mạng lúc gửi: GET chi tiết. Đã xử lý thì hiện như thành công; chưa thì mở lại nút Xử lý.
     * Không gửi lại resolve.
     */
    private fun recheck() {
        val s = _uiState.value
        if (!s.unknownOutcome || s.rechecking) return
        _uiState.update { it.copy(rechecking = true) }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            when (val result = getDetail(reconId)) {
                is AppResult.Success -> {
                    val handled = result.data.isHandled
                    onDetailLoaded(result.data)
                    _uiState.update { it.copy(unknownOutcome = false) }
                    if (handled) {
                        clearDraft()
                        _uiState.update { it.copy(selectedAction = null, selectedPaymentId = null, selectedCategoryId = null, note = "") }
                        _uiEffect.send(ReconDetailUiEffect.ShowMessage(R.string.recon_det_resolved_ok))
                    }
                }
                is AppResult.Failure -> applyLoad(result, fromRecheck = true)
                AppResult.Loading -> Unit
            }
        }
    }

    // ---------------------------------------------------------------- khác

    private fun persistDraft() {
        val s = _uiState.value
        putOrRemove(KEY_ACTION, s.selectedAction?.code)
        putOrRemove(KEY_PAYMENT, s.selectedPaymentId)
        putOrRemove(KEY_CATEGORY, s.selectedCategoryId)
    }

    private fun clearDraft() {
        savedStateHandle.remove<String>(KEY_ACTION)
        savedStateHandle.remove<String>(KEY_PAYMENT)
        savedStateHandle.remove<String>(KEY_CATEGORY)
        savedStateHandle.remove<String>(KEY_NOTE)
    }

    private fun putOrRemove(key: String, value: String?) {
        if (value == null) savedStateHandle.remove<String>(key) else savedStateHandle[key] = value
    }

    private fun emit(effect: ReconDetailUiEffect) {
        _uiEffect.trySend(effect)
    }

    private companion object {
        const val KEY_ACTION = "recon_detail_action"
        const val KEY_PAYMENT = "recon_detail_payment"
        const val KEY_CATEGORY = "recon_detail_category"
        const val KEY_NOTE = "recon_detail_note"
    }
}

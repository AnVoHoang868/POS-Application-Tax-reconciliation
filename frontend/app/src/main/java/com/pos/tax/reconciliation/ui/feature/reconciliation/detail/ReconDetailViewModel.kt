package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconErrorCode
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementLimits
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDetailUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ResolveReconUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.toLoadError
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M10 detail sheet. The server decides which actions are allowed; this ViewModel only offers those, requires a note of
 * 1..500 characters, asks for confirmation and sends the request once at a time. The resolve API has no client id,
 * so a repeated request is answered by 409 RECONCILIATION_ALREADY_RESOLVED and the detail is reloaded.
 */
@HiltViewModel
class ReconDetailViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getDetail: GetReconDetailUseCase,
    private val resolveRecon: ResolveReconUseCase,
    private val getCategories: GetExpenseCategoriesUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReconDetailUiState())
    val uiState: StateFlow<ReconDetailUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReconDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    /** Set synchronously before a resolve request starts (a state update alone is not an atomic guard). */
    private var sending = false

    init {
        viewModelScope.launch {
            permissionChecker.subscriptionReadOnly.collect { readOnly -> _uiState.update { it.copy(isReadOnly = readOnly) } }
        }
    }

    fun onEvent(event: ReconDetailUiEvent) {
        when (event) {
            is ReconDetailUiEvent.OnOpen -> open(event.id)
            ReconDetailUiEvent.OnRetry -> _uiState.value.id?.let { load(it) }
            is ReconDetailUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is ReconDetailUiEvent.OnSelectAction -> selectAction(event.action)
            is ReconDetailUiEvent.OnNoteChanged -> if (!sending) {
                _uiState.update { it.copy(note = event.text.take(StatementLimits.NOTE_MAX), submitError = null) }
            }
            is ReconDetailUiEvent.OnPickPayment -> if (!sending) _uiState.update { it.copy(paymentId = event.paymentId, submitError = null) }
            is ReconDetailUiEvent.OnPickCategory -> if (!sending) _uiState.update { it.copy(categoryId = event.categoryId, submitError = null) }
            is ReconDetailUiEvent.OnPickReason -> if (!sending) _uiState.update { it.copy(reason = event.reason, submitError = null) }
            ReconDetailUiEvent.OnRetryCategories -> loadCategories()
            ReconDetailUiEvent.OnSubmit -> if (_uiState.value.canSubmit) _uiState.update { it.copy(showConfirm = true) }
            ReconDetailUiEvent.OnDismissConfirm -> if (!sending) _uiState.update { it.copy(showConfirm = false) }
            ReconDetailUiEvent.OnConfirm -> submit()
        }
    }

    private fun open(id: String) {
        sending = false
        // Keep connectivity and plan flags, forget everything about the previous line.
        _uiState.update { ReconDetailUiState(id = id, isOnline = it.isOnline, isReadOnly = it.isReadOnly) }
        load(id)
    }

    private fun load(id: String) {
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        viewModelScope.launch {
            when (val result = getDetail(id)) {
                is AppResult.Success -> if (_uiState.value.id == id) _uiState.update { it.copy(isLoading = false, detail = result.data) }
                is AppResult.Failure -> if (_uiState.value.id == id) _uiState.update { it.copy(isLoading = false, loadError = result.error.toLoadError()) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun selectAction(action: ResolutionAction?) {
        if (sending) return
        val s = _uiState.value
        if (action != null && s.detail?.allowedActions?.contains(action) != true) return
        _uiState.update { it.copy(action = action, submitError = null, paymentId = null, categoryId = null, reason = null) }
        if (action == ResolutionAction.RECORD_OTHER_INCOME && s.categories.isEmpty()) loadCategories()
    }

    private fun loadCategories() {
        if (_uiState.value.categoriesLoading) return
        _uiState.update { it.copy(categoriesLoading = true, categoriesError = false) }
        viewModelScope.launch {
            when (val result = getCategories(ExpenseType.OTHER_INCOME, ExpenseCategoryStatus.ACTIVE)) {
                is AppResult.Success -> _uiState.update { s ->
                    // Only OTHER_INCOME categories are valid for this action (the server rejects any other type).
                    s.copy(categoriesLoading = false, categories = result.data.filter { it.type == ExpenseType.OTHER_INCOME && it.isActive })
                }
                is AppResult.Failure -> _uiState.update { it.copy(categoriesLoading = false, categoriesError = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun submit() {
        val s = _uiState.value
        val action = s.action
        val id = s.id
        if (sending || !s.canSubmit || action == null || id == null) return
        sending = true
        val params = ResolveParams(
            action = action,
            note = s.note.trim(),
            paymentId = s.paymentId.takeIf { action == ResolutionAction.MATCH_TO_PAYMENT },
            categoryId = s.categoryId.takeIf { action == ResolutionAction.RECORD_OTHER_INCOME },
            nonRevenueReason = s.reason.takeIf { action == ResolutionAction.CLASSIFY_NON_REVENUE }
        )
        _uiState.update { it.copy(submitting = true, showConfirm = false, submitError = null) }
        viewModelScope.launch {
            try {
                when (val result = resolveRecon(id, params)) {
                    is AppResult.Success -> {
                        _uiState.update { it.copy(detail = result.data, action = null) }
                        _uiEffect.send(ReconDetailUiEffect.Resolved)
                    }
                    is AppResult.Failure -> onFailure(id, result.error)
                    AppResult.Loading -> Unit
                }
            } finally {
                sending = false
                _uiState.update { it.copy(submitting = false) }
            }
        }
    }

    private suspend fun onFailure(id: String, error: AppError) {
        val code = (error as? AppError.Api)?.code
        val kind = when {
            code == ReconErrorCode.ALREADY_RESOLVED -> ResolveError.AlreadyResolved
            code == ReconErrorCode.NOT_ALLOWED -> ResolveError.NotAllowed
            code == ReconErrorCode.VALIDATION_FAILED -> ResolveError.Invalid
            error is AppError.Network && error.isTimeout -> ResolveError.Timeout
            error is AppError.Network -> ResolveError.Network
            else -> ResolveError.Generic
        }
        _uiState.update { it.copy(submitError = kind) }
        if (kind == ResolveError.AlreadyResolved || kind == ResolveError.NotAllowed) {
            // The line changed under us: fetch the fresh detail (new allowed actions or the history) and tell the lists.
            _uiState.update { it.copy(action = null) }
            load(id)
            _uiEffect.send(ReconDetailUiEffect.Stale)
        }
    }
}

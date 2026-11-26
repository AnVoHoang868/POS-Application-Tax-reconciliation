package com.pos.tax.reconciliation.ui.feature.tax.books.view

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.share.TaxExportSharer
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.BookErrorCode
import com.pos.tax.reconciliation.domain.model.tax.BookPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.TaxErrorCode
import com.pos.tax.reconciliation.domain.usecase.tax.ExportBookUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetBookUseCase
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.books.list.ARG_BOOK_CODE
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.toTaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.toTaxMessageRes
import com.pos.tax.reconciliation.ui.feature.tax.validationFields
import com.pos.tax.reconciliation.ui.feature.tax.vnToday
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** M11-B2: view one book (S1A or S2A) for a period and export it as .xlsx. Online only, nothing is cached. */
@HiltViewModel
class TaxBookViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getBook: GetBookUseCase,
    private val exportBook: ExportBookUseCase,
    private val exportSharer: TaxExportSharer
) : ViewModel() {

    private val code: String = savedStateHandle.get<String>(ARG_BOOK_CODE).orEmpty()

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<TaxBookUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxBookUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var started = false
    private var autoLoaded = false

    init {
        viewModelScope.launch { permissionChecker.taxAccessFlow().collect { onAccess(it) } }
    }

    private fun initialState(): TaxBookUiState {
        val today = clock.vnToday()
        // A half-edited period survives process death and rotation.
        val savedFrom = savedStateHandle.get<String>(KEY_FROM)?.let { VnDate.parse(it) }
        val savedTo = savedStateHandle.get<String>(KEY_TO)?.let { VnDate.parse(it) }
        val (from, to) = if (savedFrom != null && savedTo != null) savedFrom to savedTo else BookPeriodRules.currentQuarter(today)
        return TaxBookUiState(code = code, today = today, from = from, to = to, access = permissionChecker.currentTaxAccess())
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            autoLoaded = false
            loadJob?.cancel()
            _uiState.update { it.copy(book = null, isLoading = false, appliedFrom = null, appliedTo = null) }
        } else if (started && !autoLoaded) {
            loadSelected()
        }
    }

    fun onEvent(event: TaxBookUiEvent) {
        when (event) {
            TaxBookUiEvent.OnScreenResumed -> onResumed()
            TaxBookUiEvent.OnRetry -> if (canCall()) loadSelected()
            is TaxBookUiEvent.OnConnectivityChanged -> onConnectivity(event.online)
            is TaxBookUiEvent.OnFromPicked -> onFromPicked(event.date)
            is TaxBookUiEvent.OnToPicked -> setRange(_uiState.value.from, event.date)
            is TaxBookUiEvent.OnQuickRange -> quickRangeOf(event.range, _uiState.value.today).let { (f, t) -> setRange(f, t) }
            TaxBookUiEvent.OnToggleStore -> _uiState.update { it.copy(storeOpen = !it.storeOpen) }
            TaxBookUiEvent.OnExport -> export()
        }
    }

    private fun onResumed() {
        _uiState.update { it.copy(today = clock.vnToday()) }
        if (!started) {
            started = true
            if (canCall()) loadSelected()
        }
    }

    /** Back online: load a period that could not be loaded while offline. Only on a real offline-to-online change. */
    private fun onConnectivity(online: Boolean) {
        val was = _uiState.value.isOnline
        _uiState.update { it.copy(isOnline = online) }
        if (online && !was && started && canCall()) {
            val s = _uiState.value
            if (s.isDirty && s.rangeError == null && !s.isLoading && !s.forbidden) loadSelected()
        }
    }

    private fun onFromPicked(from: VnDate) {
        val to = _uiState.value.to
        if (from > to) {
            setRange(from, from)
            viewModelScope.launch { _uiEffect.send(TaxBookUiEffect.ShowMessage(R.string.m11_book_to_adjusted)) }
        } else {
            setRange(from, to)
        }
    }

    /**
     * Change the period. The end never goes before the start (the picker already blocks it; this is a second guard). A
     * valid, new period loads at once when online; offline or invalid it only updates the fields and calls nothing.
     */
    private fun setRange(from: VnDate, to: VnDate) {
        val fixedTo = if (to < from) from else to
        savedStateHandle[KEY_FROM] = from.toIso()
        savedStateHandle[KEY_TO] = fixedTo.toIso()
        _uiState.update { it.copy(from = from, to = fixedTo, serverRangeError = false) }
        val s = _uiState.value
        if (s.isDirty && s.rangeError == null && s.isOnline && canCall()) loadSelected()
    }

    private fun canCall(): Boolean = _uiState.value.let { it.access.permissionsLoaded && it.canView }

    private fun loadSelected() {
        val s = _uiState.value
        if (s.rangeError != null) return
        fetch(s.from, s.to)
    }

    /**
     * Load the book. Failure rules: 403 shows the Forbidden state; a bad `to` shows under the field; a failed reload of
     * the book already on screen keeps it and toasts; any other failure with no matching book shows the retry state.
     */
    private fun fetch(from: VnDate, to: VnDate) {
        autoLoaded = true
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null, forbidden = false) }
            when (val result = getBook(code, from, to, BOOK_ROW_LIMIT)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, book = result.data, loadError = null, appliedFrom = from, appliedTo = to, serverRangeError = false)
                }
                is AppResult.Failure -> onLoadFailure(result.error, from, to)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onLoadFailure(error: AppError, from: VnDate, to: VnDate) {
        val api = error as? AppError.Api
        val s = _uiState.value
        val samePeriod = s.book != null && from == s.appliedFrom && to == s.appliedTo
        when {
            api?.code == TaxErrorCode.PERMISSION_DENIED ->
                _uiState.update { it.copy(isLoading = false, forbidden = true, book = null, appliedFrom = null, appliedTo = null) }
            "to" in error.validationFields() || "from" in error.validationFields() ->
                _uiState.update { it.copy(isLoading = false, serverRangeError = true) }
            samePeriod -> {
                _uiState.update { it.copy(isLoading = false) }
                _uiEffect.send(TaxBookUiEffect.ShowMessage(error.toTaxMessageRes()))
            }
            // A different period failed: drop the old table so it is never read as the new period.
            else -> _uiState.update {
                it.copy(isLoading = false, book = null, appliedFrom = null, appliedTo = null, loadError = error.toTaxLoadError())
            }
        }
    }

    // ---- Export ----

    /** Exports the period on screen. `isExporting` is set before the coroutine starts, so a double tap sends one request. */
    private fun export() {
        val s = _uiState.value
        val from = s.appliedFrom ?: return
        val to = s.appliedTo ?: return
        if (!s.exportEnabled) return
        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            when (val result = exportBook(code, from, to)) {
                is AppResult.Success -> {
                    val shared = runCatching { exportSharer.save(result.data) }.getOrNull()
                    _uiState.update { it.copy(isExporting = false) }
                    // Success opens the system share sheet; no extra toast.
                    if (shared != null) _uiEffect.send(TaxBookUiEffect.ShareFile(shared))
                    else _uiEffect.send(TaxBookUiEffect.ShowMessage(R.string.m11_book_err_server))
                }
                is AppResult.Failure -> onExportFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onExportFailure(error: AppError) {
        val api = error as? AppError.Api
        _uiState.update { it.copy(isExporting = false) }
        when {
            api?.httpStatus == HTTP_RATE_LIMITED || api?.code == BookErrorCode.RATE_LIMITED -> {
                startCooldown()
                _uiEffect.send(TaxBookUiEffect.ShowMessage(R.string.m11_book_err_rate))
            }
            api?.code == TaxErrorCode.PERMISSION_DENIED -> {
                _uiState.update { it.copy(forbidden = true, book = null, appliedFrom = null, appliedTo = null) }
                _uiEffect.send(TaxBookUiEffect.ShowMessage(R.string.m11_book_err_permission_export))
            }
            "to" in error.validationFields() || "from" in error.validationFields() ->
                _uiState.update { it.copy(serverRangeError = true) }
            error is AppError.Network -> _uiEffect.send(TaxBookUiEffect.ShowMessage(R.string.m11_book_err_network))
            else -> _uiEffect.send(TaxBookUiEffect.ShowMessage(R.string.m11_book_err_server))
        }
    }

    /** After a 429 the button stays disabled for 3 seconds; nothing is retried automatically. */
    private fun startCooldown() {
        _uiState.update { it.copy(exportCoolingDown = true) }
        viewModelScope.launch {
            delay(BOOK_EXPORT_COOLDOWN_MS)
            _uiState.update { it.copy(exportCoolingDown = false) }
        }
    }

    private companion object {
        const val KEY_FROM = "bookFrom"
        const val KEY_TO = "bookTo"
        const val HTTP_RATE_LIMITED = 429
    }
}

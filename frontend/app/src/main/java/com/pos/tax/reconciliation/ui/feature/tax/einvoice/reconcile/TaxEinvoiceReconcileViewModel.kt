package com.pos.tax.reconciliation.ui.feature.tax.einvoice.reconcile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceReconciliationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceRegistrationUseCase
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.toTaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.vnToday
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

/** M11 SePay: đối chiếu theo quý. Mặc định là quý hiện tại theo giờ Việt Nam; chọn quý hoặc năm thì tải lại. */
@HiltViewModel
class TaxEinvoiceReconcileViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    clock: AppClock,
    private val getReconciliation: GetEinvoiceReconciliationUseCase,
    private val getRegistration: GetEinvoiceRegistrationUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState(clock))
    val uiState: StateFlow<TaxEinvoiceReconcileUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxEinvoiceReconcileUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var autoLoaded = false

    init {
        viewModelScope.launch { permissionChecker.taxAccessFlow().collect { onAccess(it) } }
    }

    private fun initialState(clock: AppClock): TaxEinvoiceReconcileUiState {
        val today = clock.vnToday()
        return TaxEinvoiceReconcileUiState(
            access = permissionChecker.currentTaxAccess(),
            year = today.year.coerceAtLeast(TaxPeriodRules.FIRST_YEAR),
            quarter = (today.month - 1) / MONTHS_PER_QUARTER + 1,
            years = TaxPeriodRules.selectableYears(today.year)
        )
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            autoLoaded = false
            loadJob?.cancel()
            _uiState.update { it.copy(report = null, isLoading = false) }
        } else if (!autoLoaded) {
            load()
        }
    }

    fun onEvent(event: TaxEinvoiceReconcileUiEvent) {
        when (event) {
            is TaxEinvoiceReconcileUiEvent.OnSelectYear -> select(year = event.year)
            is TaxEinvoiceReconcileUiEvent.OnSelectQuarter -> select(quarter = event.quarter)
            TaxEinvoiceReconcileUiEvent.OnRetryLoad -> load()
            is TaxEinvoiceReconcileUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is TaxEinvoiceReconcileUiEvent.OnOpenEinvoice -> viewModelScope.launch { _uiEffect.send(TaxEinvoiceReconcileUiEffect.NavigateToEinvoice(event.id)) }
            TaxEinvoiceReconcileUiEvent.OnBack -> viewModelScope.launch { _uiEffect.send(TaxEinvoiceReconcileUiEffect.NavigateBack) }
        }
    }

    private fun select(year: Int? = null, quarter: Int? = null) {
        val s = _uiState.value
        val newYear = year ?: s.year
        val newQuarter = quarter ?: s.quarter
        if ((newYear == s.year && newQuarter == s.quarter) || newQuarter !in 1..QUARTERS || newYear !in s.years) return
        _uiState.update { it.copy(year = newYear, quarter = newQuarter) }
        load()
    }

    private fun load() {
        val s = _uiState.value
        if (!s.access.permissionsLoaded || !s.canView) return
        autoLoaded = true
        loadJob?.cancel()
        val (year, quarter) = s.year to s.quarter
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null, report = null) }
            loadProvider()
            when (val result = getReconciliation(year, quarter)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, report = result.data) }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.toTaxLoadError()) }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Best effort: nếu không tải được thì giữ nhãn trung tính, không chặn màn hình. */
    private suspend fun loadProvider() {
        if (_uiState.value.providerCode != null) return
        val result = getRegistration()
        if (result is AppResult.Success) _uiState.update { it.copy(providerCode = result.data.providerCode) }
    }

    private companion object {
        const val MONTHS_PER_QUARTER = 3
        const val QUARTERS = 4
    }
}

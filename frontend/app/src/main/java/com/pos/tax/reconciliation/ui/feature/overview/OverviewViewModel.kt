package com.pos.tax.reconciliation.ui.feature.overview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetDebtSummaryUseCase
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OverviewViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getDebtSummary: GetDebtSummaryUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(OverviewUiState())
    val uiState: StateFlow<OverviewUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<OverviewUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: OverviewUiEvent) {
        when (event) {
            OverviewUiEvent.OnScreenResumed -> loadDebt()
            is OverviewUiEvent.OnTimeFilterSelected -> {
                _uiState.update { it.copy(timeFilter = event.filter) }
            }
            OverviewUiEvent.OnQuickActionSell -> {
                viewModelScope.launch { _uiEffect.send(OverviewUiEffect.NavigateToPos) }
            }
            OverviewUiEvent.OnQuickActionImport -> {
                viewModelScope.launch { _uiEffect.send(OverviewUiEffect.NavigateToImports) }
            }
            OverviewUiEvent.OnQuickActionExpense -> {
                viewModelScope.launch { _uiEffect.send(OverviewUiEffect.ShowToast("Tính năng Lập phiếu chi sắp ra mắt")) }
            }
        }
    }

    /** Thẻ nợ NCC: chỉ gọi khi có debt.pay; lỗi chỉ đặt "—", không ảnh hưởng phần còn lại của màn Tổng quan. */
    private fun loadDebt() {
        debtJob?.cancel()
        debtJob = viewModelScope.launch {
            // Sau am kill quyền chưa nạp: chờ loaded rồi mới kết luận có/không thẻ nợ.
            permissionChecker.loaded.first { it }
            loadDebtNow()
        }
    }

    private var debtJob: Job? = null

    private suspend fun loadDebtNow() {
        if (!permissionChecker.has(Permissions.DEBT_PAY)) {
            _uiState.update { it.copy(showDebt = false) }
            return
        }
        _uiState.update { it.copy(showDebt = true) }
        run {
            when (val result = getDebtSummary()) {
                is AppResult.Success ->
                    _uiState.update { it.copy(debt = CurrencyFormatter.formatVnd(result.data.totalRemain)) }
                is AppResult.Failure -> _uiState.update { it.copy(debt = "—") }
                AppResult.Loading -> Unit
            }
        }
    }
}

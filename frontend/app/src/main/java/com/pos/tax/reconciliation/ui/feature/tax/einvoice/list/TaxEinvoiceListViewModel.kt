package com.pos.tax.reconciliation.ui.feature.tax.einvoice.list

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceRegistrationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoicesUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.RegisterEinvoiceUseCase
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.ARG_EINVOICE_STATUS
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.toRegisterError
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

/** M11-E1: danh sách hóa đơn điện tử (phân trang cursor, lọc theo trạng thái và loại) cùng thẻ nghĩa vụ đăng ký. */
@HiltViewModel
class TaxEinvoiceListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getEinvoices: GetEinvoicesUseCase,
    private val getRegistration: GetEinvoiceRegistrationUseCase,
    private val registerEinvoice: RegisterEinvoiceUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        TaxEinvoiceListUiState(
            year = clock.vnToday().year,
            nowMillis = clock.nowMillis(),
            access = permissionChecker.currentTaxAccess(),
            statusFilter = statusArg(savedStateHandle.get<String>(ARG_EINVOICE_STATUS))
        )
    )
    val uiState: StateFlow<TaxEinvoiceListUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxEinvoiceListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var registrationJob: Job? = null
    private var started = false
    /** Đã có ít nhất một lần tải kể từ lúc có quyền; mất quyền thì đặt lại để có quyền lại sẽ tải lại. */
    private var autoLoaded = false
    /** Sau khi mở chi tiết (thử lại có thể đổi trạng thái), danh sách làm mới êm khi quay về. */
    private var refreshOnResume = false

    init {
        viewModelScope.launch { permissionChecker.taxAccessFlow().collect { onAccess(it) } }
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            autoLoaded = false
            loadJob?.cancel()
            moreJob?.cancel()
            registrationJob?.cancel()
            _uiState.update {
                it.copy(items = emptyList(), nextCursor = null, isLoading = false, loaded = false, registration = RegistrationState.Loading, registerDialog = null)
            }
        } else if (started && !autoLoaded) {
            reload()
            loadRegistration()
        }
    }

    fun onEvent(event: TaxEinvoiceListUiEvent) {
        when (event) {
            TaxEinvoiceListUiEvent.OnScreenResumed -> onResumed()
            TaxEinvoiceListUiEvent.OnRetry -> if (canCall()) reload()
            TaxEinvoiceListUiEvent.OnRefresh -> if (canCall()) {
                reload(pullToRefresh = true)
                loadRegistration()
            }
            is TaxEinvoiceListUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            is TaxEinvoiceListUiEvent.OnStatusSelected -> changeFilter(event.status != _uiState.value.statusFilter) { it.copy(statusFilter = event.status) }
            is TaxEinvoiceListUiEvent.OnKindSelected -> changeFilter(event.kind != _uiState.value.kindFilter) { it.copy(kindFilter = event.kind) }
            TaxEinvoiceListUiEvent.OnOpenKindSheet -> _uiState.update { it.copy(kindSheet = true) }
            TaxEinvoiceListUiEvent.OnDismissKindSheet -> _uiState.update { it.copy(kindSheet = false) }
            TaxEinvoiceListUiEvent.OnClearFilters -> changeFilter(true) { it.copy(statusFilter = null, kindFilter = null) }
            TaxEinvoiceListUiEvent.OnLoadMore -> loadMore()
            TaxEinvoiceListUiEvent.OnRetryLoadMore -> {
                _uiState.update { it.copy(loadMoreError = false) }
                loadMore()
            }
            is TaxEinvoiceListUiEvent.OnOpenItem -> {
                refreshOnResume = true
                viewModelScope.launch { _uiEffect.send(TaxEinvoiceListUiEffect.NavigateToEinvoice(event.item.id)) }
            }
            TaxEinvoiceListUiEvent.OnOpenMissing -> viewModelScope.launch { _uiEffect.send(TaxEinvoiceListUiEffect.NavigateToMissing) }
            TaxEinvoiceListUiEvent.OnOpenSetup -> viewModelScope.launch { _uiEffect.send(TaxEinvoiceListUiEffect.NavigateToSetup) }
            TaxEinvoiceListUiEvent.OnOpenReconcile -> viewModelScope.launch { _uiEffect.send(TaxEinvoiceListUiEffect.NavigateToReconcile) }
            TaxEinvoiceListUiEvent.OnRetryRegistration -> loadRegistration()
            TaxEinvoiceListUiEvent.OnOpenRegisterDialog -> if (_uiState.value.writeEnabled) _uiState.update { it.copy(registerDialog = RegisterDialogState()) }
            TaxEinvoiceListUiEvent.OnDismissRegisterDialog -> _uiState.update { s -> if (s.registerDialog?.loading == true) s else s.copy(registerDialog = null) }
            TaxEinvoiceListUiEvent.OnConfirmRegister -> register()
        }
    }

    private fun onResumed() {
        _uiState.update { it.copy(nowMillis = clock.nowMillis()) }
        if (!started) {
            started = true
            if (canCall()) {
                reload()
                loadRegistration()
            }
        } else if (refreshOnResume && canCall()) {
            refreshOnResume = false
            reload(pullToRefresh = true)
        }
    }

    private fun changeFilter(changed: Boolean, change: (TaxEinvoiceListUiState) -> TaxEinvoiceListUiState) {
        if (!changed) return
        _uiState.update(change)
        if (canCall()) reload()
    }

    private fun canCall(): Boolean {
        val s = _uiState.value
        return s.access.permissionsLoaded && s.canView
    }

    /** Tải lại từ trang đầu. Lỗi trang đầu thay cả danh sách bằng khối lỗi; kéo làm mới lỗi thì giữ dòng cũ. */
    private fun reload(pullToRefresh: Boolean = false) {
        autoLoaded = true
        loadJob?.cancel()
        moreJob?.cancel()
        val filter = _uiState.value.filter
        loadJob = viewModelScope.launch {
            _uiState.update {
                if (pullToRefresh && it.loaded) it.copy(isRefreshing = true, loadError = null, loadMoreError = false)
                else it.copy(
                    isLoading = true, isRefreshing = false, isLoadingMore = false, loadError = null, loadMoreError = false,
                    items = emptyList(), nextCursor = null, loaded = false
                )
            }
            when (val result = getEinvoices(filter, null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false, isRefreshing = false, loaded = true, items = result.data.items.distinctBy { e -> e.id },
                        nextCursor = result.data.nextCursor, nowMillis = clock.nowMillis()
                    )
                }
                is AppResult.Failure -> _uiState.update {
                    if (it.loaded) it.copy(isRefreshing = false)
                    else it.copy(isLoading = false, isRefreshing = false, loadError = result.error.toTaxLoadError())
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadMore() {
        val s = _uiState.value
        val cursor = s.nextCursor ?: return
        if (s.isLoadingMore || s.isLoading || s.loadMoreError || !canCall()) return
        val filter = s.filter
        moreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            when (val result = getEinvoices(filter, cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoadingMore = false, items = mergeById(it.items, result.data.items), nextCursor = result.data.nextCursor)
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoadingMore = false, loadMoreError = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Trang sau có thể trùng dòng cuối trang trước khi có hóa đơn mới; khóa LazyColumn không được trùng. */
    private fun mergeById(old: List<Einvoice>, more: List<Einvoice>): List<Einvoice> {
        val seen = old.map { it.id }.toHashSet()
        return old + more.filter { seen.add(it.id) }
    }

    private fun loadRegistration() {
        if (!canCall()) return
        registrationJob?.cancel()
        registrationJob = viewModelScope.launch {
            _uiState.update { it.copy(registration = RegistrationState.Loading) }
            when (val result = getRegistration()) {
                is AppResult.Success -> _uiState.update { it.copy(registration = RegistrationState.Loaded(result.data)) }
                is AppResult.Failure -> _uiState.update { it.copy(registration = RegistrationState.Error) }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Đăng ký với nhà cung cấp (W-E6). Nút chỉ bấm một lần tại một thời điểm; lỗi hiện trong hộp. */
    private fun register() {
        val s = _uiState.value
        val dialog = s.registerDialog ?: return
        if (dialog.loading || !s.writeEnabled) return
        _uiState.update { it.copy(registerDialog = RegisterDialogState(loading = true)) }
        viewModelScope.launch {
            when (val result = registerEinvoice()) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(registration = RegistrationState.Loaded(result.data), registerDialog = null) }
                    _uiEffect.send(TaxEinvoiceListUiEffect.ShowMessage(R.string.m11_einv_reg_done))
                    if (canCall()) reload(pullToRefresh = true)
                }
                is AppResult.Failure -> _uiState.update { it.copy(registerDialog = RegisterDialogState(error = result.error.toRegisterError())) }
                AppResult.Loading -> Unit
            }
        }
    }
}

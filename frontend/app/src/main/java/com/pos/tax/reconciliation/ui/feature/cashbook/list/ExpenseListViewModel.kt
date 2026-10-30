package com.pos.tax.reconciliation.ui.feature.cashbook.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetCashbookAccountOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpensesUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.loadErrorRes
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

/** M9-S1: danh sách phiếu thu chi (lọc, thẻ tổng từ `summary`, phân trang cursor). */
@HiltViewModel
class ExpenseListViewModel @Inject constructor(
    private val savedStateHandle: androidx.lifecycle.SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getExpenses: GetExpensesUseCase,
    private val getCategories: GetExpenseCategoriesUseCase,
    private val getAccountOptions: GetCashbookAccountOptionsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ExpenseListUiState(
            // Bộ lọc giữ qua việc tiến trình bị thu hồi (CR-M9-01).
            filter = savedStateHandle.get<ListFilter>(KEY_FILTER) ?: ListFilter(),
            canReport = permissionChecker.canViewCashbookReport(),
            isReadOnly = permissionChecker.subscriptionReadOnly.value,
            today = VnDate.fromMillis(clock.nowMillis())
        )
    )
    val uiState: StateFlow<ExpenseListUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ExpenseListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var firstLoadDone = false

    init {
        viewModelScope.launch {
            permissionChecker.subscriptionReadOnly.collect { ro -> _uiState.update { it.copy(isReadOnly = ro) } }
        }
        viewModelScope.launch {
            permissionChecker.canViewBalances.collect {
                _uiState.update { it.copy(canReport = permissionChecker.canViewCashbookReport()) }
            }
        }
    }

    fun onEvent(event: ExpenseListUiEvent) {
        when (event) {
            ExpenseListUiEvent.OnScreenResumed -> {
                // Quay lại từ form hoặc chi tiết thì tải lại để thấy phiếu mới hoặc trạng thái ĐÃ HỦY.
                _uiState.update { it.copy(today = VnDate.fromMillis(clock.nowMillis())) }
                reload(showSkeleton = !firstLoadDone)
                if (!firstLoadDone) {
                    // Tên danh mục và tài khoản cho chip lọc; lỗi thì tải lại khi mở bảng chọn.
                    loadCategories()
                    loadAccounts()
                }
                firstLoadDone = true
            }
            ExpenseListUiEvent.OnRetry -> reload(showSkeleton = true)
            // Thông báo ghi phiếu từ form (qua savedStateHandle của mục back stack): hiện Snackbar kèm "Xem".
            ExpenseListUiEvent.OnHighlightConsumed -> _uiState.update { it.copy(highlightId = null) }
            is ExpenseListUiEvent.OnPostedNotice -> viewModelScope.launch {
                _uiState.update { it.copy(highlightId = event.notice.expenseId) }
                _uiEffect.send(ExpenseListUiEffect.ShowPosted(event.notice.expenseId, event.notice.code, event.notice.amount))
            }
            is ExpenseListUiEvent.OnTypeSelected -> applyFilter { f ->
                val keepCategory = f.categoryId?.takeIf { id ->
                    event.type == null || _uiState.value.categories.firstOrNull { it.id == id }?.type == event.type
                }
                f.copy(type = event.type, categoryId = keepCategory)
            }
            is ExpenseListUiEvent.OnPeriodSelected -> {
                if (event.period == ListPeriod.CUSTOM) {
                    // Mở khung chọn ngày, chưa đổi lọc cho đến khi "Áp dụng".
                    _uiState.update {
                        it.copy(
                            sheet = ListSheet.PERIOD,
                            draftFrom = it.filter.customFrom, draftTo = it.filter.customTo, draftError = null
                        )
                    }
                } else {
                    _uiState.update { it.copy(sheet = null) }
                    applyFilter { it.copy(period = event.period, customFrom = null, customTo = null) }
                }
            }
            is ExpenseListUiEvent.OnDraftFromChanged -> _uiState.update { state ->
                // Chọn "Từ" sau "Đến" thì "Đến" tự bằng "Từ".
                val to = state.draftTo?.takeIf { it >= event.date } ?: event.date.takeIf { state.draftTo != null }
                state.copy(draftFrom = event.date, draftTo = to, draftError = null)
            }
            is ExpenseListUiEvent.OnDraftToChanged -> _uiState.update { state ->
                val from = state.draftFrom
                if (from != null && event.date < from) {
                    state.copy(draftTo = event.date, draftError = R.string.m9_list_period_err_order)
                } else {
                    state.copy(draftTo = event.date, draftError = null)
                }
            }
            ExpenseListUiEvent.OnApplyCustomRange -> applyCustomRange()
            is ExpenseListUiEvent.OnCategorySelected -> {
                _uiState.update { it.copy(sheet = null) }
                applyFilter { it.copy(categoryId = event.categoryId) }
            }
            is ExpenseListUiEvent.OnAccountSelected -> {
                _uiState.update { it.copy(sheet = null) }
                applyFilter { it.copy(accountId = event.accountId) }
            }
            ExpenseListUiEvent.OnClearFilters -> applyFilter { ListFilter() }
            is ExpenseListUiEvent.OnOpenSheet -> openSheet(event.sheet)
            ExpenseListUiEvent.OnDismissSheet -> _uiState.update { it.copy(sheet = null, draftError = null) }
            ExpenseListUiEvent.OnLoadMore -> loadMore()
            ExpenseListUiEvent.OnRetryLoadMore -> {
                _uiState.update { it.copy(loadMoreError = false) }
                loadMore()
            }
            is ExpenseListUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }

    private fun openSheet(sheet: ListSheet) {
        _uiState.update { it.copy(sheet = sheet) }
        when (sheet) {
            ListSheet.CATEGORY -> if (_uiState.value.categoriesState != LoadState.Loaded) loadCategories()
            ListSheet.ACCOUNT -> if (_uiState.value.accountsState != LoadState.Loaded) loadAccounts()
            ListSheet.PERIOD -> _uiState.update {
                it.copy(draftFrom = it.filter.customFrom, draftTo = it.filter.customTo, draftError = null)
            }
        }
    }

    private fun loadCategories() {
        viewModelScope.launch {
            _uiState.update { it.copy(categoriesState = LoadState.Loading) }
            when (val result = getCategories(null, null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(categories = result.data, categoriesState = LoadState.Loaded)
                }
                is AppResult.Failure -> _uiState.update { it.copy(categoriesState = LoadState.Error) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadAccounts() {
        viewModelScope.launch {
            _uiState.update { it.copy(accountsState = LoadState.Loading) }
            // Gồm cả tài khoản ngừng/đã đóng vì phiếu cũ vẫn thuộc chúng (C-14). Không có số dư.
            when (val result = getAccountOptions(includeInactive = true)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(accountOptions = result.data, accountsState = LoadState.Loaded)
                }
                is AppResult.Failure -> _uiState.update { it.copy(accountsState = LoadState.Error) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun applyCustomRange() {
        val state = _uiState.value
        val from = state.draftFrom
        val to = state.draftTo
        if (from == null || to == null) return
        if (to < from) {
            _uiState.update { it.copy(draftError = R.string.m9_list_period_err_order) }
            return
        }
        _uiState.update { it.copy(sheet = null, draftError = null) }
        applyFilter { it.copy(period = ListPeriod.CUSTOM, customFrom = from, customTo = to) }
    }

    /** Đổi bộ lọc: về trang đầu, bỏ dữ liệu cũ (hiện khung xương), tải lại. */
    private fun applyFilter(transform: (ListFilter) -> ListFilter) {
        _uiState.update { it.copy(filter = transform(it.filter)) }
        savedStateHandle[KEY_FILTER] = _uiState.value.filter
        reload(showSkeleton = true)
    }

    private fun reload(showSkeleton: Boolean) {
        loadJob?.cancel()
        moreJob?.cancel()
        val filter = _uiState.value.filter
        val today = VnDate.fromMillis(clock.nowMillis())
        loadJob = viewModelScope.launch {
            _uiState.update {
                if (showSkeleton) {
                    it.copy(
                        isLoading = true, isLoadingMore = false, loadErrorRes = null, loadMoreError = false,
                        items = emptyList(), summary = null, nextCursor = null, total = null
                    )
                } else {
                    it.copy(isLoadingMore = false, loadErrorRes = null, loadMoreError = false)
                }
            }
            when (val result = getExpenses(filter.toApi(today), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        items = result.data.items,
                        summary = result.data.summary,
                        total = result.data.total,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> handleLoadFailure(result)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun handleLoadFailure(result: AppResult.Failure) {
        when (result.error.apiCode) {
            CashbookErrorCode.PERMISSION_DENIED -> {
                _uiState.update { it.copy(isLoading = false) }
                _uiEffect.send(ExpenseListUiEffect.Close)
            }
            CashbookErrorCode.SUBSCRIPTION_READ_ONLY -> {
                permissionChecker.setSubscriptionReadOnly(true)
                _uiState.update { it.copy(isLoading = false) }
            }
            // Tham số lọc sai: đặt lại bộ lọc mặc định (UI đã ràng buộc nên hiếm).
            CashbookErrorCode.VALIDATION_FAILED -> {
                _uiState.update { it.copy(isLoading = false) }
                _uiEffect.send(ExpenseListUiEffect.ShowMessage(R.string.m9_err_validation_generic))
                if (!_uiState.value.filter.isDefault) applyFilter { ListFilter() }
            }
            // Danh mục hoặc tài khoản trong bộ lọc không còn (D-07): bỏ khỏi bộ lọc.
            CashbookErrorCode.NOT_FOUND -> {
                _uiState.update { it.copy(isLoading = false) }
                _uiEffect.send(ExpenseListUiEffect.ShowMessage(R.string.m9_err_not_found_generic))
                if (_uiState.value.filter.categoryId != null || _uiState.value.filter.accountId != null) {
                    applyFilter { it.copy(categoryId = null, accountId = null) }
                } else {
                    _uiState.update { it.copy(loadErrorRes = R.string.m9_list_load_error) }
                }
            }
            else -> _uiState.update {
                it.copy(isLoading = false, loadErrorRes = result.error.loadErrorRes(R.string.m9_list_load_error))
            }
        }
    }

    private fun loadMore() {
        val state = _uiState.value
        val cursor = state.nextCursor ?: return
        if (state.isLoadingMore || state.isLoading || state.loadMoreError) return
        val filter = state.filter
        val today = VnDate.fromMillis(clock.nowMillis())
        moreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            when (val result = getExpenses(filter.toApi(today), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        items = it.items + result.data.items,
                        nextCursor = result.data.nextCursor,
                        // summary và total giống hệt mọi trang: giữ của trang đầu, không tự cộng.
                        total = result.data.total ?: it.total
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoadingMore = false, loadMoreError = true) }
                AppResult.Loading -> Unit
            }
        }
    }


    private companion object {
        const val KEY_FILTER = "expenseListFilter"
    }
}

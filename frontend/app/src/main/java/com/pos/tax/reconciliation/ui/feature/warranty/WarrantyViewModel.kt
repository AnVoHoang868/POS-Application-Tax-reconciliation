package com.pos.tax.reconciliation.ui.feature.warranty

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.data.local.memory.WarrantyItemCache
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyBrowse
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.usecase.warranty.ListWarrantyUseCase
import com.pos.tax.reconciliation.domain.usecase.warranty.SearchWarrantyUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch

internal const val KEY_QUERY_TEXT = "warranty_q_text"
internal const val KEY_ACTIVE_QUERY = "warranty_q_active"
internal const val KEY_BROWSE = "warranty_browse"
private const val PERMISSION_WAIT_MS = 20_000L

/**
 * M6-W1: tra cứu bảo hành. Chỉ đọc. Tìm khi bấm Tìm (không tìm theo từng phím); mỗi yêu cầu mới hủy yêu cầu cũ và
 * chỉ phản hồi MỚI NHẤT được áp dụng (mã yêu cầu tăng dần). Không đệm bền; không tự tính trạng thái hay số ngày.
 */
@HiltViewModel
class WarrantyViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val itemCache: WarrantyItemCache,
    private val searchWarranty: SearchWarrantyUseCase,
    private val listWarranty: ListWarrantyUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(restoreState())
    val uiState: StateFlow<WarrantyUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<WarrantyUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var requestSeq = 0

    /** Màn hình hợp lệ gần nhất, để khôi phục khi yêu cầu mới bị giới hạn tốc độ (429). */
    private var lastGood: WarrantyUiState? = null

    init {
        start()
    }

    private fun restoreState(): WarrantyUiState {
        // Chỉ kết luận "không có quyền" khi quyền đã nạp xong; sau thu hồi tiến trình thì chờ (loading).
        val loaded = permissionChecker.loaded.value
        val allowed = !loaded || permissionChecker.has(Permissions.SALE_CREATE)
        val browse = savedStateHandle.get<String>(KEY_BROWSE)?.let { n -> WarrantyBrowse.entries.firstOrNull { it.name == n } }
            ?: WarrantyBrowse.ACTIVE
        return WarrantyUiState(
            queryText = savedStateHandle.get<String>(KEY_QUERY_TEXT).orEmpty(),
            activeQuery = savedStateHandle.get<String>(KEY_ACTIVE_QUERY),
            browse = browse,
            noPermission = !allowed,
            isLoading = allowed
        )
    }

    /** Bắt đầu tải: nếu quyền chưa nạp (sau am kill) thì chờ nạp xong rồi mới kết luận có/không quyền và tải. */
    private fun start() {
        if (permissionChecker.loaded.value) {
            if (permissionChecker.has(Permissions.SALE_CREATE)) loadFirst() else clearData()
            return
        }
        _uiState.update { it.copy(isLoading = true, noPermission = false, loadError = null) }
        loadJob = viewModelScope.launch {
            val ready = withTimeoutOrNull(PERMISSION_WAIT_MS) { permissionChecker.loaded.first { it } }
            when {
                ready == null -> _uiState.update { it.copy(isLoading = false, loadError = WarrantyLoadError.Network) }
                permissionChecker.has(Permissions.SALE_CREATE) -> loadFirst()
                else -> _uiState.update { it.copy(noPermission = true, isLoading = false) }
            }
        }
    }

    fun onEvent(event: WarrantyUiEvent) {
        when (event) {
            is WarrantyUiEvent.OnQueryChanged -> onQueryChanged(event.raw)
            WarrantyUiEvent.OnSearch -> onSearch()
            WarrantyUiEvent.OnClear -> onClear()
            is WarrantyUiEvent.OnBrowseSelected -> onBrowse(event.browse)
            WarrantyUiEvent.OnRetry -> if (!permissionChecker.loaded.value) start() else if (!_uiState.value.noPermission) loadFirst()
            WarrantyUiEvent.OnRefresh -> if (!_uiState.value.noPermission) loadFirst(keepItems = true)
            WarrantyUiEvent.OnLoadMore, WarrantyUiEvent.OnRetryLoadMore -> loadMore()
            is WarrantyUiEvent.OnItemClicked -> {
                itemCache.put(event.item, _uiState.value.loadedAtMillis ?: clock.nowMillis())
                send(WarrantyUiEffect.NavigateToDetail(event.item.invoiceDetailId))
            }
            WarrantyUiEvent.OnScanClicked -> send(WarrantyUiEffect.OpenScanner)
            is WarrantyUiEvent.OnScanned -> onScanned(event.raw)
            WarrantyUiEvent.OnManualEntry -> send(WarrantyUiEffect.FocusQuery)
            WarrantyUiEvent.OnDetailNotFound -> {
                send(WarrantyUiEffect.ShowMessage(R.string.m6_detail_not_found))
                loadFirst()
            }
            WarrantyUiEvent.OnResumed -> onResumed()
            is WarrantyUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }

    private fun onQueryChanged(raw: String) {
        val typed = WarrantyInput.sanitizeTyped(raw)
        // Chỉ báo "Đã cắt" khi DÁN: một lần thay đổi tăng >= PASTE_MIN_GROWTH ký tự. Gõ nhanh/IME gộp chữ tăng vài ký tự mỗi lần nên không báo.
        val grew = raw.length - _uiState.value.queryText.length
        if (typed.cut && isPaste(grew)) send(WarrantyUiEffect.ShowMessage(R.string.m6_input_trimmed))
        savedStateHandle[KEY_QUERY_TEXT] = typed.text
        _uiState.update { it.copy(queryText = typed.text, queryErrorRes = null) }
    }

    private fun onSearch() {
        val s = _uiState.value
        if (s.noPermission || !WarrantyInput.canSearch(s.queryText)) return
        if (!s.isOnline) {
            _uiState.update { it.copy(queryErrorRes = R.string.m6_err_offline_search) }
            send(WarrantyUiEffect.FocusQuery)
            return
        }
        // Không chặn khi lần trước chưa xong: yêu cầu cũ bị hủy, chỉ phản hồi mới nhất được áp dụng.
        setActiveQuery(WarrantyInput.forSend(s.queryText))
        loadFirst()
    }

    private fun onClear() {
        savedStateHandle[KEY_QUERY_TEXT] = ""
        val wasSearching = _uiState.value.isSearchMode
        _uiState.update { it.copy(queryText = "", queryErrorRes = null) }
        if (wasSearching) {
            setActiveQuery(null)
            loadFirst()
        }
    }

    private fun onBrowse(browse: WarrantyBrowse?) {
        val s = _uiState.value
        if (s.isSearchMode || s.noPermission) return
        // null (chạm lại chip đang chọn) quay về tab mặc định.
        val target = browse ?: WarrantyBrowse.ACTIVE
        if (target == s.browse && s.items.isNotEmpty() && !s.isLoading) return
        savedStateHandle[KEY_BROWSE] = target.name
        _uiState.update { it.copy(browse = target) }
        loadFirst()
    }

    private fun onScanned(raw: String) {
        when (val scan = WarrantyInput.evaluateScan(raw)) {
            is WarrantyInput.Scan.Valid -> {
                savedStateHandle[KEY_QUERY_TEXT] = scan.code
                _uiState.update { it.copy(queryText = scan.code, queryErrorRes = null) }
                send(WarrantyUiEffect.ShowMessage(R.string.m6_scanned_toast, scan.code))
                setActiveQuery(scan.code)
                loadFirst()
            }
            is WarrantyInput.Scan.Invalid -> {
                savedStateHandle[KEY_QUERY_TEXT] = scan.filtered
                _uiState.update { it.copy(queryText = scan.filtered, queryErrorRes = R.string.m6_err_scan_invalid) }
                send(WarrantyUiEffect.FocusQuery)
            }
        }
    }

    private fun onResumed() {
        val s = _uiState.value
        val last = s.lastLoadDate ?: return
        if (s.noPermission || s.isLoading) return
        if (last != VnDate.fromMillis(clock.nowMillis())) loadFirst()
    }

    private fun setActiveQuery(q: String?) {
        savedStateHandle[KEY_ACTIVE_QUERY] = q
        _uiState.update { it.copy(activeQuery = q) }
    }

    private fun clearData() {
        _uiState.update { it.copy(items = emptyList(), total = null, nextCursor = null, isLoading = false, loadError = null) }
    }

    /** Tải trang đầu của chế độ hiện tại. [keepItems] (kéo làm mới) giữ danh sách cho tới khi có kết quả. */
    private fun loadFirst(keepItems: Boolean = false) {
        loadJob?.cancel()
        moreJob?.cancel()
        val seq = ++requestSeq
        val s = _uiState.value
        _uiState.update {
            it.copy(
                isLoading = !keepItems, isRefreshing = keepItems, isLoadingMore = false,
                loadError = null, loadMoreError = false, rateLimited = false,
                items = if (keepItems) it.items else emptyList(),
                nextCursor = if (keepItems) it.nextCursor else null,
                total = if (keepItems) it.total else null,
                mix = if (keepItems) it.mix else null
            )
        }
        loadJob = viewModelScope.launch {
            val result = fetch(s.activeQuery, s.browse, null)
            // Chỉ phản hồi của yêu cầu MỚI NHẤT được áp dụng.
            if (seq == requestSeq) handleFirst(result)
        }
    }

    private suspend fun fetch(query: String?, browse: WarrantyBrowse, cursor: String?): AppResult<PagedResult<WarrantyItem>> =
        if (query != null) searchWarranty(query, cursor) else listWarranty(browse.status, cursor)

    private fun handleFirst(result: AppResult<PagedResult<WarrantyItem>>) {
        when (result) {
            is AppResult.Success -> onFirstSuccess(result.data)
            is AppResult.Failure -> onFirstFailure(classifyWarrantyFailure(result.error))
            AppResult.Loading -> Unit
        }
    }

    private fun onFirstSuccess(page: PagedResult<WarrantyItem>) {
        val now = clock.nowMillis()
        _uiState.update {
            it.copy(
                items = page.items, total = page.total, nextCursor = page.nextCursor, mix = statusMix(page.items),
                isLoading = false, isRefreshing = false, loadError = null, noPermission = false, rateLimited = false,
                loadedAt = VnTime.formatTime(IsoDate.fromMillis(now)), lastLoadDate = VnDate.fromMillis(now), loadedAtMillis = now
            )
        }
        lastGood = _uiState.value
    }

    private fun onFirstFailure(failure: WarrantyFailure) {
        when (failure) {
            WarrantyFailure.PermissionDenied -> _uiState.update {
                it.copy(noPermission = true, items = emptyList(), total = null, nextCursor = null, isLoading = false, isRefreshing = false)
            }
            WarrantyFailure.InvalidQuery -> {
                // Lỗi q: dưới ô tìm, về chế độ duyệt, giữ chữ để người dùng sửa.
                setActiveQuery(null)
                _uiState.update { it.copy(isLoading = false, isRefreshing = false, queryErrorRes = R.string.m6_err_query_invalid) }
                send(WarrantyUiEffect.FocusQuery)
                loadFirst()
            }
            WarrantyFailure.RateLimited -> restoreAfterRateLimit()
            WarrantyFailure.Network, WarrantyFailure.Server -> _uiState.update {
                it.copy(
                    isLoading = false, isRefreshing = false, items = emptyList(), total = null, nextCursor = null, mix = null,
                    loadError = if (failure == WarrantyFailure.Network) WarrantyLoadError.Network else WarrantyLoadError.Server
                )
            }
        }
    }

    /** 429: KHÔNG xóa danh sách. Khôi phục màn hình hợp lệ gần nhất (kể cả truy vấn/tab) và báo "gọi quá nhanh". */
    private fun restoreAfterRateLimit() {
        val good = lastGood
        send(WarrantyUiEffect.ShowMessage(R.string.m6_err_rate_limited))
        if (good == null) {
            _uiState.update { it.copy(isLoading = false, isRefreshing = false, loadError = WarrantyLoadError.Server) }
            return
        }
        savedStateHandle[KEY_ACTIVE_QUERY] = good.activeQuery
        savedStateHandle[KEY_BROWSE] = good.browse.name
        _uiState.update {
            it.copy(
                activeQuery = good.activeQuery, browse = good.browse, items = good.items, total = good.total,
                nextCursor = good.nextCursor, mix = good.mix, loadedAt = good.loadedAt, lastLoadDate = good.lastLoadDate,
                loadedAtMillis = good.loadedAtMillis, isLoading = false, isRefreshing = false, loadError = null, rateLimited = true
            )
        }
    }

    private fun loadMore() {
        val s = _uiState.value
        val cursor = s.nextCursor ?: return
        if (s.isLoading || s.isLoadingMore || s.isRefreshing) return
        val seq = requestSeq
        _uiState.update { it.copy(isLoadingMore = true, loadMoreError = false) }
        moreJob = viewModelScope.launch {
            val result = fetch(s.activeQuery, s.browse, cursor)
            if (seq != requestSeq) return@launch
            when (result) {
                is AppResult.Success -> _uiState.update {
                    // Không trùng dòng nếu máy chủ trả lại (an toàn); giữ thứ tự máy chủ.
                    val known = it.items.map { i -> i.invoiceDetailId }.toHashSet()
                    it.copy(
                        items = it.items + result.data.items.filter { i -> i.invoiceDetailId !in known },
                        nextCursor = result.data.nextCursor, total = result.data.total ?: it.total, isLoadingMore = false
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoadingMore = false, loadMoreError = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun send(effect: WarrantyUiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }
}

/** Ngưỡng tăng độ dài một lần để coi là DÁN (gõ nhanh hoặc bộ gõ gộp chữ chỉ tăng vài ký tự mỗi lần). */
internal const val PASTE_MIN_GROWTH = 10

internal fun isPaste(growth: Int): Boolean = growth >= PASTE_MIN_GROWTH

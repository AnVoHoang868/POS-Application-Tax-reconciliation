package com.pos.tax.reconciliation.ui.feature.warranty

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.share.WarrantyShareOptions
import com.pos.tax.reconciliation.core.share.WarrantySharer
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.data.local.memory.WarrantyItemCache
import com.pos.tax.reconciliation.domain.usecase.warranty.GetWarrantyUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch

const val ARG_INVOICE_DETAIL_ID = "invoiceDetailId"
private const val PERMISSION_WAIT_MS = 20_000L

/**
 * M6-W2: chi tiết thiết bị. Hiện ngay dữ liệu thẻ (nếu có) rồi gọi `GET /warranty/{id}`; 404 hoặc id không phải UUID
 * quay về danh sách và bỏ dữ liệu khỏi màn và kho. Chia sẻ ảnh vẽ cục bộ từ dữ liệu đã tải, không gọi API.
 */
@HiltViewModel
class WarrantyDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val itemCache: WarrantyItemCache,
    private val getWarranty: GetWarrantyUseCase,
    private val sharer: WarrantySharer
) : ViewModel() {

    private val id: String = savedStateHandle.get<String>(ARG_INVOICE_DETAIL_ID).orEmpty()

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<WarrantyDetailUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<WarrantyDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        start()
    }

    /** Quyền chưa nạp (sau am kill) thì chờ nạp xong rồi mới kết luận; id sai thì về danh sách. */
    private fun start() {
        viewModelScope.launch {
            if (!permissionChecker.loaded.value) {
                val ready = withTimeoutOrNull(PERMISSION_WAIT_MS) { permissionChecker.loaded.first { it } }
                if (ready == null) {
                    _uiState.update { it.copy(isLoading = false, loadError = if (it.item == null) WarrantyLoadError.Network else null) }
                    return@launch
                }
            }
            when {
                !permissionChecker.has(Permissions.SALE_CREATE) -> _uiState.update { it.copy(noPermission = true, isLoading = false) }
                !isUuid(id) -> notFound()
                else -> refresh()
            }
        }
    }

    private fun initialState(): WarrantyDetailUiState {
        val cached = itemCache.get(id)
        return WarrantyDetailUiState(item = cached?.item, isLoading = cached == null, dataMillis = cached?.loadedAtMillis)
    }

    fun onEvent(event: WarrantyDetailUiEvent) {
        when (event) {
            WarrantyDetailUiEvent.OnRetry -> if (!permissionChecker.loaded.value) start() else if (!_uiState.value.noPermission) refresh()
            WarrantyDetailUiEvent.OnShare -> share()
            is WarrantyDetailUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }

    private fun refresh() {
        _uiState.update { it.copy(isRefreshing = true, isLoading = it.item == null, loadError = null, refreshFailed = false) }
        viewModelScope.launch {
            when (val result = getWarranty(id)) {
                is AppResult.Success -> {
                    val now = clock.nowMillis()
                    itemCache.put(result.data, now)
                    _uiState.update {
                        it.copy(
                            item = result.data, isLoading = false, isRefreshing = false, loadError = null, refreshFailed = false,
                            loadedAt = VnTime.formatTime(IsoDate.fromMillis(now)), dataMillis = now
                        )
                    }
                }
                is AppResult.Failure -> onFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private fun onFailure(error: AppError) {
        val failure = classifyWarrantyFailure(error)
        val hadData = _uiState.value.item != null
        when {
            // 404 NOT_FOUND và 400 (id sai): quay về danh sách; không giữ dữ liệu cũ dù đã lấy từ kho.
            (error as? AppError.Api)?.code == "NOT_FOUND" || failure == WarrantyFailure.InvalidQuery -> notFound()
            failure == WarrantyFailure.PermissionDenied -> _uiState.update { it.copy(noPermission = true, isLoading = false, isRefreshing = false) }
            hadData -> {
                _uiState.update {
                    it.copy(
                        isLoading = false, isRefreshing = false, refreshFailed = true,
                        loadedAt = it.loadedAt ?: it.dataMillis?.let { ms -> VnTime.formatTime(IsoDate.fromMillis(ms)) }
                    )
                }
                send(WarrantyDetailUiEffect.RefreshFailed)
            }
            else -> _uiState.update {
                it.copy(
                    isLoading = false, isRefreshing = false,
                    loadError = if (failure == WarrantyFailure.Network) WarrantyLoadError.Network else WarrantyLoadError.Server
                )
            }
        }
    }

    private fun notFound() {
        itemCache.remove(id)
        _uiState.update { it.copy(item = null, notFound = true, isLoading = false, isRefreshing = false, refreshFailed = false) }
        send(WarrantyDetailUiEffect.NotFound)
    }

    private fun share() {
        val s = _uiState.value
        val item = s.item ?: return
        if (s.isSharing) return
        _uiState.update { it.copy(isSharing = true) }
        val options = WarrantyShareOptions(
            colors = warrantyShareColors(),
            asOfMillis = s.dataMillis ?: clock.nowMillis(),
            viewedOnly = s.viewedOnly
        )
        viewModelScope.launch {
            runCatching { sharer.create(item, options) }
                .onSuccess { file ->
                    _uiState.update { it.copy(isSharing = false) }
                    send(WarrantyDetailUiEffect.ShareReady(sharer.chooser(file)))
                }
                .onFailure {
                    _uiState.update { it.copy(isSharing = false) }
                    send(WarrantyDetailUiEffect.ShareFailed)
                }
        }
    }

    private fun send(effect: WarrantyDetailUiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }

    /** Rời màn chi tiết: bỏ ảnh chia sẻ đã tạo (có tên khách) khỏi cache. */
    override fun onCleared() {
        sharer.clearFiles()
    }

    companion object {
        private val UUID_REGEX = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        fun isUuid(value: String): Boolean = UUID_REGEX.matches(value)
    }
}

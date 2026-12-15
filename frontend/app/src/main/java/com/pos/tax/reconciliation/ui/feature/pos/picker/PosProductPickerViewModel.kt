package com.pos.tax.reconciliation.ui.feature.pos.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.pos.tax.reconciliation.domain.usecase.pos.GetStockLevelsUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.SearchCatalogRemoteUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.SearchCatalogUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.SyncCatalogUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Bảng chọn sản phẩm của POS: tìm trong bộ đệm Room (không gọi mạng mỗi lần gõ, AGENT_FRONTEND 5.2).
 * Nguồn dữ liệu là [SearchCatalogUseCase] nên đổi nguồn không ảnh hưởng giao diện.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class PosProductPickerViewModel @Inject constructor(
    private val search: SearchCatalogUseCase,
    private val searchRemote: SearchCatalogRemoteUseCase,
    private val syncCatalog: SyncCatalogUseCase,
    private val getStockLevels: GetStockLevelsUseCase
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val refreshing = MutableStateFlow(false)
    private val syncError = MutableStateFlow<String?>(null)
    private val searchingRemote = MutableStateFlow(false)
    private val stock = MutableStateFlow<Map<String, StockLevel>>(emptyMap())

    private val results = query
        .debounce(DEBOUNCE_MS)
        .distinctUntilChanged()
        .flatMapLatest { search(it) }

    val uiState: StateFlow<PosProductPickerUiState> = combine(
        combine(query, results, refreshing, syncError, searchingRemote) { q, products, busy, error, remote ->
            PosProductPickerUiState(query = q, products = products, isRefreshing = busy, syncError = error, isSearchingRemote = remote)
        },
        stock
    ) { state, levels -> state.copy(stock = levels) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PosProductPickerUiState())

    init {
        // Mở bảng chọn mà bộ đệm trống hoặc cũ thì tải ngay (không chờ lần mở app sau).
        viewModelScope.launch { runSync(force = false) }
        viewModelScope.launch {
            results.map { products -> products.map { it.id } }
                .distinctUntilChanged()
                .debounce(STOCK_DEBOUNCE_MS)
                .collectLatest { refreshStock(it) }
        }
        // Kết hợp: tìm trong bộ đệm trước; không có kết quả thì hỏi máy chủ, kết quả được ghi vào bộ đệm
        // nên luồng tìm trong bộ đệm tự hiện ra. Mất mạng thì bỏ qua, vẫn dùng bộ đệm.
        viewModelScope.launch {
            query.debounce(REMOTE_DEBOUNCE_MS)
                .distinctUntilChanged()
                .collectLatest { q ->
                    if (q.isBlank()) return@collectLatest
                    if (search(q).first().isNotEmpty()) return@collectLatest
                    searchingRemote.value = true
                    try {
                        searchRemote(q)
                    } finally {
                        searchingRemote.value = false
                    }
                }
        }
    }

    /**
     * Tồn luôn hỏi máy chủ, không lấy từ bộ đệm (AGENT_FRONTEND 5.2): mỗi lần danh sách hiện đổi thì hỏi tồn của các
     * sản phẩm đang hiện. Lỗi mạng thì bỏ qua: dòng không có số tồn, chốt đơn vẫn kiểm.
     */
    private suspend fun refreshStock(productIds: List<String>) {
        if (productIds.isEmpty()) return
        val result = getStockLevels(productIds)
        if (result is AppResult.Success) stock.update { it + result.data }
    }

    private suspend fun runSync(force: Boolean) {
        refreshing.value = true
        syncError.value = when (val result = syncCatalog(force)) {
            is AppResult.Failure -> result.error.displayMessage
            else -> null
        }
        refreshing.value = false
    }

    fun onEvent(event: PosProductPickerUiEvent) {
        when (event) {
            is PosProductPickerUiEvent.OnQueryChanged -> query.value = event.value
            PosProductPickerUiEvent.OnRefresh -> viewModelScope.launch {
                runSync(force = true)
                refreshStock(uiState.value.products.map { it.id })
            }
            PosProductPickerUiEvent.OnShown -> viewModelScope.launch { refreshStock(uiState.value.products.map { it.id }) }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 200L
        const val REMOTE_DEBOUNCE_MS = 400L
        const val STOCK_DEBOUNCE_MS = 300L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

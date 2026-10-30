package com.pos.tax.reconciliation.ui.feature.warranty

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyBrowse
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem

/** Loại lỗi tải trang đầu (không hiện chuỗi kỹ thuật, AC-M6-63). */
enum class WarrantyLoadError { Network, Server }

/**
 * W1: tra cứu bảo hành (tìm và duyệt theo trạng thái). Chỉ `queryText`, `activeQuery`, `browse` được lưu qua
 * SavedStateHandle; danh sách (có SĐT khách) không bao giờ vào Bundle.
 */
data class WarrantyUiState(
    val queryText: String = "",
    /** Truy vấn đã gửi; khác null nghĩa là đang ở chế độ tìm. */
    val activeQuery: String? = null,
    val browse: WarrantyBrowse = WarrantyBrowse.ACTIVE,
    val items: List<WarrantyItem> = emptyList(),
    val total: Long? = null,
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: WarrantyLoadError? = null,
    val loadMoreError: Boolean = false,
    @StringRes val queryErrorRes: Int? = null,
    val noPermission: Boolean = false,
    val isOnline: Boolean = true,
    /** Giờ VN (hh:mm) lúc tải xong gần nhất; dùng cho nhãn "Dữ liệu lúc …" khi mất mạng. */
    val loadedAt: String? = null,
    val lastLoadDate: VnDate? = null,
    val loadedAtMillis: Long? = null,
    /** Tóm tắt "x còn bảo hành · y hết bảo hành" tính một lần từ trang đầu để không đổi khi cuộn. */
    val mix: StatusMix? = null,
    /** Biểu ngữ "Gọi quá nhanh" (429): danh sách giữ nguyên. */
    val rateLimited: Boolean = false
) {
    val isSearchMode: Boolean get() = activeQuery != null
    val canSearch: Boolean get() = WarrantyInput.canSearch(queryText)
    val showStale: Boolean get() = !isOnline && items.isNotEmpty() && loadedAt != null
    val showCounter: Boolean get() = WarrantyInput.showCounter(queryText)
    val isEmptyResult: Boolean get() = !isLoading && loadError == null && items.isEmpty() && lastLoadDate != null
}

sealed interface WarrantyUiEvent {
    data class OnQueryChanged(val raw: String) : WarrantyUiEvent
    data object OnSearch : WarrantyUiEvent
    data object OnClear : WarrantyUiEvent
    data class OnBrowseSelected(val browse: WarrantyBrowse?) : WarrantyUiEvent
    data object OnRetry : WarrantyUiEvent
    data object OnRefresh : WarrantyUiEvent
    data object OnLoadMore : WarrantyUiEvent
    data object OnRetryLoadMore : WarrantyUiEvent
    data class OnItemClicked(val item: WarrantyItem) : WarrantyUiEvent
    data object OnScanClicked : WarrantyUiEvent
    data class OnScanned(val raw: String) : WarrantyUiEvent
    data object OnManualEntry : WarrantyUiEvent
    data object OnDetailNotFound : WarrantyUiEvent
    data object OnResumed : WarrantyUiEvent
    data class OnConnectivityChanged(val online: Boolean) : WarrantyUiEvent
}

sealed interface WarrantyUiEffect {
    data class NavigateToDetail(val invoiceDetailId: String) : WarrantyUiEffect
    data object OpenScanner : WarrantyUiEffect
    data object FocusQuery : WarrantyUiEffect
    data class ShowMessage(@StringRes val messageRes: Int, val arg: String? = null) : WarrantyUiEffect
}

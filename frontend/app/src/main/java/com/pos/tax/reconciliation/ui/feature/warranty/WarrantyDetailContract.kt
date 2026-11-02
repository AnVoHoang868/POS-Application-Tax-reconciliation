package com.pos.tax.reconciliation.ui.feature.warranty

import android.content.Intent
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem

/** W2: chi tiết thiết bị. Dữ liệu từ thẻ hiện ngay, rồi làm mới từ máy chủ. */
data class WarrantyDetailUiState(
    val item: WarrantyItem? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    /** Chưa có dữ liệu mà tải lỗi. */
    val loadError: WarrantyLoadError? = null,
    /** Có dữ liệu từ thẻ nhưng làm mới lỗi: giữ dữ liệu, đánh dấu cũ. */
    val refreshFailed: Boolean = false,
    val notFound: Boolean = false,
    val noPermission: Boolean = false,
    val isSharing: Boolean = false,
    val isOnline: Boolean = true,
    val loadedAt: String? = null,
    /** Thời điểm (epoch ms) của dữ liệu đang hiện: lần làm mới thành công hoặc lúc W1 tải. */
    val dataMillis: Long? = null
) {
    val showStale: Boolean get() = item != null && (refreshFailed || !isOnline) && loadedAt != null
    val canShare: Boolean get() = item != null && !isSharing
    /** Làm mới thất bại: ảnh chia sẻ ghi "lúc xem" thay vì "tại ngày". */
    val viewedOnly: Boolean get() = refreshFailed || (item != null && loadedAt == null)
}

sealed interface WarrantyDetailUiEvent {
    data object OnRetry : WarrantyDetailUiEvent
    data object OnShare : WarrantyDetailUiEvent
    data class OnConnectivityChanged(val online: Boolean) : WarrantyDetailUiEvent
}

sealed interface WarrantyDetailUiEffect {
    /** 404 hoặc id sai: quay về danh sách kèm thông báo. */
    data object NotFound : WarrantyDetailUiEffect
    data object RefreshFailed : WarrantyDetailUiEffect
    data object ShareFailed : WarrantyDetailUiEffect
    data class ShareReady(val intent: Intent) : WarrantyDetailUiEffect
}

package com.pos.tax.reconciliation.ui.feature.reconciliation.unverified

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue

/** Mặc định khi máy chủ chưa trả `grace_hours` (m10-spec 5.8: `manual_confirm_review_hours` mặc định 48). */
const val DEFAULT_GRACE_HOURS = 48

/** Dòng "Sao kê nhập gần nhất" lấy từ tổng quan: [iso] null là chưa nhập lần nào; [stale] là quá hạn cảnh báo nhập. */
@Immutable
data class LastImportInfo(val iso: String?, val stale: Boolean)

/** Số quá hạn hiển thị: dưới 24 giờ thì theo giờ, từ 24 giờ trở lên thì theo ngày (làm tròn xuống). */
data class OverdueLabel(val value: Int, val inDays: Boolean) {
    companion object {
        fun of(overdueHours: Int): OverdueLabel {
            val hours = overdueHours.coerceAtLeast(0)
            return if (hours >= 24) OverdueLabel(hours / 24, inDays = true) else OverdueLabel(hours, inDays = false)
        }
    }
}

@Immutable
data class UnverifiedUiState(
    val permissionsLoaded: Boolean = false,
    /** reconciliation.manage: chỉ ADMIN thấy màn này (spec 3.2). */
    val canUse: Boolean = false,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    val planUnsupported: Boolean = false,

    val items: List<UnverifiedPayment> = emptyList(),
    val nextCursor: String? = null,
    /** Giờ ân hạn do máy chủ trả (hiện trong chú thích). */
    val graceHours: Int = DEFAULT_GRACE_HOURS,
    val lastImport: LastImportInfo? = null,

    /** Đang tải trang đầu (khung xương). */
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val loadError: ReconIssue? = null,
    val loadMoreError: Boolean = false
) {
    val hasMore: Boolean get() = nextCursor != null

    /** Nút "Nhập sao kê" mở được: có quyền, thuê bao còn hiệu lực, có mạng, gói có tính năng. */
    val importEnabled: Boolean get() = canUse && isOnline && !isReadOnly && !planUnsupported

    val isEmpty: Boolean get() = !loading && loadError == null && items.isEmpty()
}

sealed interface UnverifiedUiEvent {
    /** Mỗi lần màn hiện lại (ON_RESUME): tải lại để khoản đã khớp sau khi nhập sao kê biến mất. */
    data object OnScreenResumed : UnverifiedUiEvent
    data object OnRetry : UnverifiedUiEvent
    data object OnLoadMore : UnverifiedUiEvent
    data object OnRetryLoadMore : UnverifiedUiEvent
    data class OnOpenInvoice(val invoiceId: String) : UnverifiedUiEvent
    data object OnImportClicked : UnverifiedUiEvent
    data class OnConnectivityChanged(val online: Boolean) : UnverifiedUiEvent
}

sealed interface UnverifiedUiEffect {
    data class NavigateToInvoice(val invoiceId: String) : UnverifiedUiEffect
    data object NavigateToImport : UnverifiedUiEffect

    /** 403 PERMISSION_DENIED: rời màn (thông báo toàn cục do ErrorHandler lo). */
    data object Close : UnverifiedUiEffect
    data class ShowMessage(@StringRes val messageRes: Int) : UnverifiedUiEffect
}

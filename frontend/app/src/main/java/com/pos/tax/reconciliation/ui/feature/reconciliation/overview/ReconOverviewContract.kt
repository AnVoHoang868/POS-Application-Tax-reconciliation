package com.pos.tax.reconciliation.ui.feature.reconciliation.overview

import androidx.compose.runtime.Immutable
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodDraft
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodFilter
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPeriod

/** Thẻ chạm được ở tổng quan. Thẻ "Đã khớp" KHÔNG chạm được (đã chốt: chỉ thông tin). */
enum class OverviewTile { DIFF, UNMATCHED, PENDING }

/**
 * Tham số mở danh sách "Cần xử lý" (S3) từ một thẻ của tổng quan. [results] là mã kết quả phân cách bằng dấu phẩy
 * (null = tất cả); [status] là "UNHANDLED". [fromIso], [toIso] giữ cùng kỳ đang xem để số trên thẻ và danh sách khớp nhau.
 */
data class TodoLaunch(
    val results: String?,
    val status: String,
    val fromIso: String?,
    val toIso: String?
)

@Immutable
data class ReconOverviewUiState(
    val permissionsLoaded: Boolean = false,
    /** reconciliation.manage; không có thì không gọi API. */
    val canUse: Boolean = false,
    /** account.manage: hiện liên kết "Điều chỉnh quỹ" khi số dư lệch. */
    val canOpenAccounts: Boolean = false,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    /** 403 ENTITLEMENT_REQUIRED: thay toàn nội dung bằng khối "Gói không hỗ trợ". */
    val planUnsupported: Boolean = false,

    val period: PeriodFilter = PeriodFilter(),
    /** Khác null thì bảng "Chọn khoảng ngày" đang mở. */
    val periodDraft: PeriodDraft? = null,
    /** Hôm nay theo giờ Việt Nam (giới hạn Date Picker). */
    val today: VnDate = VnDate(1970, 1, 1),
    val nowMillis: Long = 0L,

    val loading: Boolean = true,
    val dashboard: ReconDashboard? = null,
    val error: ReconIssue? = null
) {
    /** Nhập sao kê mở được: có quyền, gói còn hiệu lực, có mạng, gói có tính năng. */
    val importEnabled: Boolean get() = canUse && isOnline && !isReadOnly && !planUnsupported

    /** Cửa hàng chưa có dữ liệu đối soát nào và chưa nhập sao kê nào (khi chưa lọc kỳ): trạng thái rỗng. */
    val showEmpty: Boolean get() = dashboard?.isEmpty == true && period.period == ReconPeriod.ALL

    /** Có lọc kỳ nhưng không có số liệu trong kỳ: các thẻ về 0 kèm chú "Không có dữ liệu trong kỳ này". */
    val showFilterEmpty: Boolean
        get() = dashboard?.let { it.counts.total == 0 && it.unhandledCount == 0 } == true && period.period != ReconPeriod.ALL

    /** Lý do nút nhập mờ (mạng, hết hạn) hoặc null khi bấm được. */
    val importHint: ImportHint?
        get() = when {
            !isOnline -> ImportHint.OFFLINE
            isReadOnly -> ImportHint.EXPIRED
            else -> null
        }
}

enum class ImportHint { OFFLINE, EXPIRED }

sealed interface ReconOverviewUiEvent {
    /** Mỗi lần tab hiện lại (ON_RESUME): tải lại, kể cả khi quay về từ nhập sao kê hoặc xử lý sai lệch. */
    data object OnScreenResumed : ReconOverviewUiEvent
    data object OnRetry : ReconOverviewUiEvent
    data class OnPeriodSelected(val period: ReconPeriod) : ReconOverviewUiEvent
    data class OnDraftFromPicked(val date: VnDate) : ReconOverviewUiEvent
    data class OnDraftToPicked(val date: VnDate) : ReconOverviewUiEvent
    data object OnApplyPeriod : ReconOverviewUiEvent
    data object OnDismissPeriodSheet : ReconOverviewUiEvent
    data object OnClearFilter : ReconOverviewUiEvent
    data object OnImportClicked : ReconOverviewUiEvent

    /** Chạm thẻ "Lần nhập gần nhất" của một tài khoản: mở nhập sao kê với tài khoản đó đã chọn. */
    data class OnAccountImportClicked(val accountId: String) : ReconOverviewUiEvent
    data class OnTileClicked(val tile: OverviewTile) : ReconOverviewUiEvent

    /** Chạm hàng "Chưa thấy tiền về": mở S4 (chỉ đọc). */
    data object OnUnverifiedClicked : ReconOverviewUiEvent

    /** Liên kết "Nhập tay một giao dịch": mở S5. */
    data object OnManualClicked : ReconOverviewUiEvent
    data object OnAdjustFundClicked : ReconOverviewUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ReconOverviewUiEvent
}

sealed interface ReconOverviewUiEffect {
    /** [accountId] null: không chọn sẵn tài khoản. */
    data class NavigateToImport(val accountId: String?) : ReconOverviewUiEffect
    data class NavigateToTodo(val launch: TodoLaunch) : ReconOverviewUiEffect
    data object NavigateToAccounts : ReconOverviewUiEffect
    data object NavigateToUnverified : ReconOverviewUiEffect
    data object NavigateToManual : ReconOverviewUiEffect
}

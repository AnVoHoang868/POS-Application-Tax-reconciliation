package com.pos.tax.reconciliation.ui.feature.tax.overview

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.TaxSummary
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError

/** M11-S1: tổng quan thuế của một năm (chỉ đọc). */
data class TaxOverviewUiState(
    val year: Int = TaxPeriodRules.FIRST_YEAR,
    val years: List<Int> = listOf(TaxPeriodRules.FIRST_YEAR),
    /** Quyền và gói; cờ quyền chưa nạp xong thì chưa kết luận "không có quyền". */
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val summary: TaxSummary? = null,
    /** Lần tải đầu hoặc đổi năm chưa có dữ liệu. */
    val isLoading: Boolean = false,
    /** Làm mới khi đã có dữ liệu: giữ nội dung cũ, chỉ hiện chỉ báo nhỏ. */
    val isRefreshing: Boolean = false,
    /** Chỉ có nghĩa khi chưa có [summary]; làm mới thất bại đi qua Snackbar. */
    val loadError: TaxLoadError? = null
) {
    val canView: Boolean get() = access.canView
    val canManage: Boolean get() = access.canManage
    val isReadOnly: Boolean get() = access.isReadOnly
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    /** Nút ghi (Lập hồ sơ) bật khi có quyền quản lý, gói còn hạn và có mạng. */
    val writeEnabled: Boolean get() = canManage && !isReadOnly && isOnline

    /** Rỗng: chưa có hồ sơ và chưa có doanh thu (spec mục 4.3). */
    val isEmpty: Boolean get() = summary?.let { !it.profileExists && it.revenueCumulative == 0L } == true
}

sealed interface TaxOverviewUiEvent {
    data object OnScreenResumed : TaxOverviewUiEvent
    data object OnRetry : TaxOverviewUiEvent
    data class OnYearSelected(val year: Int) : TaxOverviewUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxOverviewUiEvent
    data class OnProfileSaved(val year: Int) : TaxOverviewUiEvent
    data object OnOpenProfile : TaxOverviewUiEvent
    data object OnOpenDeclarations : TaxOverviewUiEvent
    /** Mở danh sách hóa đơn điện tử (E1); [status] là tham số lọc tùy chọn. */
    data class OnOpenEinvoices(val status: String? = null) : TaxOverviewUiEvent
    /** Mở màn hóa đơn bán thiếu hóa đơn điện tử (E3). */
    data object OnOpenEinvoiceMissing : TaxOverviewUiEvent
    /** Open the list of books (S1a, S2a). */
    data object OnOpenBooks : TaxOverviewUiEvent
}

sealed interface TaxOverviewUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int, val intArg: Int? = null) : TaxOverviewUiEffect
    data class NavigateToProfile(val year: Int) : TaxOverviewUiEffect
    data class NavigateToDeclarations(val year: Int) : TaxOverviewUiEffect
    data class NavigateToEinvoices(val status: String?) : TaxOverviewUiEffect
    data class NavigateToEinvoiceMissing(val year: Int) : TaxOverviewUiEffect
    data object NavigateToBooks : TaxOverviewUiEffect
}

/** Năm đang xem, giữ qua việc tiến trình bị thu hồi. */
internal const val KEY_OVERVIEW_YEAR = "taxOverviewYear"

internal fun initialYear(saved: Int?, today: VnDate): Int = saved ?: today.year

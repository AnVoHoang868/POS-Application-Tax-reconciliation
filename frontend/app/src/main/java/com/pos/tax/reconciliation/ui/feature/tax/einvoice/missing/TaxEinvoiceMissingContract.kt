package com.pos.tax.reconciliation.ui.feature.tax.einvoice.missing

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceMissingRules
import com.pos.tax.reconciliation.domain.model.tax.MissingEinvoice
import com.pos.tax.reconciliation.domain.model.tax.MissingReport
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError

/** Lỗi khoảng ngày hiện ngay dưới ô "Đến ngày" (không gọi API khi còn lỗi nhập). */
enum class RangeError { TooLong, Future, Server }

/** Cách đặt nhanh khoảng ngày. */
enum class QuickRange { Year, Quarter, Last30Days }

/** M11-E3: hóa đơn bán chưa có hóa đơn điện tử (báo cáo chỉ đọc, không xuất bù). */
data class TaxEinvoiceMissingUiState(
    val today: VnDate = VnDate(EinvoiceMissingRules.MIN_YEAR, 1, 1),
    /** Khoảng ngày đang chọn trong hai ô. */
    val from: VnDate = VnDate(EinvoiceMissingRules.MIN_YEAR, 1, 1),
    val to: VnDate = VnDate(EinvoiceMissingRules.MIN_YEAR, 1, 1),
    /** Khoảng ngày của lần tải gần nhất (null khi chưa tải). */
    val appliedFrom: VnDate? = null,
    val appliedTo: VnDate? = null,
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val report: MissingReport? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadError: TaxLoadError? = null,
    /** Lỗi `to` do máy chủ trả (VALIDATION_FAILED); đổi ngày thì xóa. */
    val serverRangeError: Boolean = false,
    val periodOpen: Boolean = true
) {
    val canView: Boolean get() = access.canView
    val isReadOnly: Boolean get() = access.isReadOnly
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    /** Lỗi nhập của khoảng ngày; null = hợp lệ. Ngày kết thúc trước ngày bắt đầu không chọn được ở bộ chọn nên không có ở đây. */
    val rangeError: RangeError?
        get() = when {
            to > today -> RangeError.Future
            EinvoiceMissingRules.isTooLong(from, to) -> RangeError.TooLong
            serverRangeError -> RangeError.Server
            else -> null
        }

    val isDirty: Boolean get() = from != appliedFrom || to != appliedTo

    /** "Áp dụng" bật khi khoảng hợp lệ, có thay đổi, có mạng và không đang tải. */
    val applyEnabled: Boolean get() = rangeError == null && isDirty && isOnline && !isLoading

    val count: Int get() = report?.count ?: 0
    val isEmptyReport: Boolean get() = report != null && report.items.isEmpty() && report.count == 0
}

sealed interface TaxEinvoiceMissingUiEvent {
    data object OnScreenResumed : TaxEinvoiceMissingUiEvent
    data object OnRetry : TaxEinvoiceMissingUiEvent
    data object OnRefresh : TaxEinvoiceMissingUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxEinvoiceMissingUiEvent
    data class OnFromPicked(val date: VnDate) : TaxEinvoiceMissingUiEvent
    data class OnToPicked(val date: VnDate) : TaxEinvoiceMissingUiEvent
    data class OnQuickRange(val range: QuickRange) : TaxEinvoiceMissingUiEvent
    data object OnApply : TaxEinvoiceMissingUiEvent
    data object OnTogglePeriod : TaxEinvoiceMissingUiEvent
    data class OnOpenItem(val item: MissingEinvoice) : TaxEinvoiceMissingUiEvent
}

sealed interface TaxEinvoiceMissingUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : TaxEinvoiceMissingUiEffect
    data class NavigateToEinvoice(val id: String) : TaxEinvoiceMissingUiEffect
}

/** Khoảng ngày nhanh theo hôm nay (giờ Việt Nam): năm nay, quý này, 30 ngày qua (gồm cả hôm nay). */
fun quickRangeOf(range: QuickRange, today: VnDate): Pair<VnDate, VnDate> = when (range) {
    QuickRange.Year -> VnDate(today.year, 1, 1) to today
    QuickRange.Quarter -> VnDate(today.year, (today.month - 1) / 3 * 3 + 1, 1) to today
    QuickRange.Last30Days -> today.plusDays(-(QUICK_DAYS - 1)) to today
}

private const val QUICK_DAYS = 30L

/** Năm đang xem từ tham số route: 0 hoặc thiếu nghĩa là năm hiện tại; khoảng mặc định là 01/01 đến hôm nay. */
internal fun defaultRange(argYear: Int?, today: VnDate): Pair<VnDate, VnDate> {
    val year = argYear?.takeIf { it >= EinvoiceMissingRules.MIN_YEAR } ?: today.year
    val start = VnDate(year, 1, 1)
    val end = if (year == today.year) today else VnDate(year, 12, 31).let { if (it > today) today else it }
    return (if (start > end) end else start) to end
}

package com.pos.tax.reconciliation.ui.feature.cashbook.list

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseFilter
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseSummary
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState

/** Lối tắt thời gian của danh sách phiếu (thiết kế M9 mục 3.4). */
enum class ListPeriod { TODAY, LAST_7_DAYS, THIS_MONTH, LAST_MONTH, ALL, CUSTOM }

/**
 * Bộ lọc danh sách. Mặc định: mọi loại, "Tháng này" (giờ Việt Nam), mọi danh mục, mọi tài khoản.
 */
@kotlinx.parcelize.Parcelize
data class ListFilter(
    val type: ExpenseType? = null,
    val period: ListPeriod = ListPeriod.THIS_MONTH,
    val customFrom: VnDate? = null,
    val customTo: VnDate? = null,
    val categoryId: String? = null,
    val accountId: String? = null
) : android.os.Parcelable {
    val isDefault: Boolean get() = this == ListFilter()

    /** Khoảng ngày (từ, đến) theo giờ Việt Nam; null = không giới hạn. */
    fun range(today: VnDate): Pair<VnDate?, VnDate?> = when (period) {
        ListPeriod.TODAY -> today to today
        ListPeriod.LAST_7_DAYS -> today.plusDays(-6) to today
        ListPeriod.THIS_MONTH -> today.firstOfMonth() to today
        ListPeriod.LAST_MONTH -> today.firstOfPreviousMonth() to today.lastOfPreviousMonth()
        ListPeriod.ALL -> null to null
        ListPeriod.CUSTOM -> customFrom to customTo
    }

    fun toApi(today: VnDate): ExpenseFilter {
        val (from, to) = range(today)
        return ExpenseFilter(
            type = type,
            from = from?.toIso(),
            to = to?.toIso(),
            categoryId = categoryId,
            accountId = accountId
        )
    }
}

enum class ListSheet { PERIOD, CATEGORY, ACCOUNT }

data class ExpenseListUiState(
    val filter: ListFilter = ListFilter(),
    val items: List<Expense> = emptyList(),
    /** Lấy nguyên từ máy chủ; null thì ẩn thẻ tổng, không tự cộng các trang đã tải. */
    val summary: ExpenseSummary? = null,
    val total: Long? = null,
    val nextCursor: String? = null,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    @StringRes val loadErrorRes: Int? = null,
    val loadMoreError: Boolean = false,
    val categories: List<ExpenseCategory> = emptyList(),
    val categoriesState: LoadState = LoadState.Loading,
    val accountOptions: List<CashbookAccountOption> = emptyList(),
    val accountsState: LoadState = LoadState.Loading,
    val sheet: ListSheet? = null,
    /** Bản nháp trong bảng "Chọn khoảng ngày". */
    val draftFrom: VnDate? = null,
    val draftTo: VnDate? = null,
    @StringRes val draftError: Int? = null,
    val canReport: Boolean = false,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    /** Phiếu vừa lập từ form: hàng này nháy nổi bật ~0,9 giây khi về danh sách (UI xóa sau khi nháy). */
    val highlightId: String? = null,
    /** Hôm nay theo giờ Việt Nam, dùng cho giới hạn Date Picker và nhóm ngày. */
    val today: VnDate = VnDate(1970, 1, 1)
) {
    /** Chi tiền, Thu tiền mở được: gói còn hiệu lực và có mạng. */
    val writeEnabled: Boolean get() = !isReadOnly && isOnline
    val hasActiveFilters: Boolean get() = !filter.isDefault
    val isEmptyUnfiltered: Boolean get() = items.isEmpty() && !hasActiveFilters
    val showBottomBar: Boolean get() = !(isLoading && items.isEmpty()) && loadErrorRes == null && !isEmptyUnfiltered
}

sealed interface ExpenseListUiEvent {
    data object OnScreenResumed : ExpenseListUiEvent
    data object OnRetry : ExpenseListUiEvent
    data object OnHighlightConsumed : ExpenseListUiEvent
    data class OnPostedNotice(val notice: com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice) : ExpenseListUiEvent
    data class OnTypeSelected(val type: ExpenseType?) : ExpenseListUiEvent
    data class OnPeriodSelected(val period: ListPeriod) : ExpenseListUiEvent
    data class OnDraftFromChanged(val date: VnDate) : ExpenseListUiEvent
    data class OnDraftToChanged(val date: VnDate) : ExpenseListUiEvent
    data object OnApplyCustomRange : ExpenseListUiEvent
    data class OnCategorySelected(val categoryId: String?) : ExpenseListUiEvent
    data class OnAccountSelected(val accountId: String?) : ExpenseListUiEvent
    data object OnClearFilters : ExpenseListUiEvent
    data class OnOpenSheet(val sheet: ListSheet) : ExpenseListUiEvent
    data object OnDismissSheet : ExpenseListUiEvent
    data object OnLoadMore : ExpenseListUiEvent
    data object OnRetryLoadMore : ExpenseListUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ExpenseListUiEvent
}

sealed interface ExpenseListUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : ExpenseListUiEffect
    data class ShowPosted(val expenseId: String, val code: String, val amount: Long) : ExpenseListUiEffect

    /** Máy chủ trả PERMISSION_DENIED: thoát về menu Thêm. */
    data object Close : ExpenseListUiEffect
}

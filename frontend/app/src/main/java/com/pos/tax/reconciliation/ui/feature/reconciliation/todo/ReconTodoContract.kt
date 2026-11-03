package com.pos.tax.reconciliation.ui.feature.reconciliation.todo

import android.os.Parcelable
import androidx.compose.runtime.Immutable
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconListItem
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodDraft
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodFilter
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import kotlinx.parcelize.Parcelize

/** Bộ lọc kết quả (chọn một). [DIFF] (thiếu hoặc thừa) chỉ hiện chip khi đang chọn, để khớp thẻ "Lệch tiền" ở tổng quan. */
enum class ResultFilter(val results: Set<ReconResult>) {
    ALL(emptySet()),
    UNMATCHED(setOf(ReconResult.UNMATCHED)),
    UNDERPAID(setOf(ReconResult.UNDERPAID)),
    OVERPAID(setOf(ReconResult.OVERPAID)),
    DIFF(setOf(ReconResult.UNDERPAID, ReconResult.OVERPAID));

    companion object {
        /** Tập kết quả nhận từ thẻ tổng quan thành bộ lọc; tập lạ thì [ALL] (không lọc). */
        fun fromResults(results: Set<ReconResult>): ResultFilter =
            entries.firstOrNull { it.results == results } ?: ALL

        /** `result=UNDERPAID,OVERPAID` từ route thành tập kết quả; giá trị lạ bị bỏ. */
        fun parse(csv: String?): ResultFilter =
            fromResults(csv.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { ReconResult.fromCode(it) }
                .filter { it != ReconResult.UNKNOWN }.toSet())
    }
}

/** Hai tab: "Chưa xử lý" (UNHANDLED) và "Đã xử lý" (RESOLVED và IGNORED, đúng giá trị máy chủ dùng). */
enum class TodoTab(val statuses: Set<ProcessingStatus>) {
    PENDING(setOf(ProcessingStatus.UNHANDLED)),
    HANDLED(setOf(ProcessingStatus.RESOLVED, ProcessingStatus.IGNORED));

    companion object {
        /** `status` từ route: "UNHANDLED" hoặc "RESOLVED" (và IGNORED) thành tab. Mặc định "Chưa xử lý". */
        fun parse(code: String?): TodoTab = when (code?.trim()?.uppercase()) {
            "RESOLVED", "IGNORED", "HANDLED" -> HANDLED
            else -> PENDING
        }
    }
}

/** Bộ lọc danh sách S3. Giữ qua xoay màn hình và thu hồi tiến trình. */
@Parcelize
data class TodoFilter(
    val result: ResultFilter = ResultFilter.ALL,
    val tab: TodoTab = TodoTab.PENDING,
    val period: PeriodFilter = PeriodFilter()
) : Parcelable {
    val isDefault: Boolean get() = result == ResultFilter.ALL && period.isDefault

    fun toApi(today: VnDate) = ReconFilter(
        results = result.results,
        statuses = tab.statuses,
        fromIso = period.fromIso(today),
        toIso = period.toIso(today)
    )
}

@Immutable
data class ReconTodoUiState(
    val permissionsLoaded: Boolean = false,
    val canUse: Boolean = false,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    val planUnsupported: Boolean = false,

    val filter: TodoFilter = TodoFilter(),
    val periodDraft: PeriodDraft? = null,
    val today: VnDate = VnDate(1970, 1, 1),

    val items: List<ReconListItem> = emptyList(),
    val nextCursor: String? = null,
    /** Đang tải trang đầu (khung xương 6 hàng, bộ lọc khóa). */
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    /** Lỗi tải trang đầu: khối lỗi giữa màn kèm "Thử lại". */
    val loadError: ReconIssue? = null,
    /** Lỗi tải trang sau: hàng cuối "Không tải thêm được · Thử lại". */
    val loadMoreError: Boolean = false
) {
    val hasMore: Boolean get() = nextCursor != null

    /** Nhập sao kê mở được (nút ở trạng thái rỗng): có quyền, còn hiệu lực, có mạng. */
    val importEnabled: Boolean get() = canUse && isOnline && !isReadOnly && !planUnsupported

    val isEmpty: Boolean get() = !loading && loadError == null && items.isEmpty()

    /** Rỗng và chưa lọc, tab "Chưa xử lý": hướng dẫn nhập sao kê. */
    val isEmptyPendingUnfiltered: Boolean get() = isEmpty && filter.tab == TodoTab.PENDING && filter.isDefault

    /** Rỗng ở tab "Đã xử lý" khi chưa lọc. */
    val isEmptyHandledUnfiltered: Boolean get() = isEmpty && filter.tab == TodoTab.HANDLED && filter.isDefault

    /** Rỗng có bộ lọc. */
    val isEmptyFiltered: Boolean get() = isEmpty && !filter.isDefault
}

sealed interface ReconTodoUiEvent {
    /** Mỗi lần màn hiện lại (ON_RESUME): tải lại để thẻ vừa xử lý biến khỏi tab "Chưa xử lý". */
    data object OnScreenResumed : ReconTodoUiEvent
    data object OnRetry : ReconTodoUiEvent
    data class OnResultFilterSelected(val filter: ResultFilter) : ReconTodoUiEvent
    data class OnTabSelected(val tab: TodoTab) : ReconTodoUiEvent
    data class OnPeriodSelected(val period: com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPeriod) : ReconTodoUiEvent
    data class OnDraftFromPicked(val date: VnDate) : ReconTodoUiEvent
    data class OnDraftToPicked(val date: VnDate) : ReconTodoUiEvent
    data object OnApplyPeriod : ReconTodoUiEvent
    data object OnDismissPeriodSheet : ReconTodoUiEvent
    data object OnClearFilters : ReconTodoUiEvent
    data object OnLoadMore : ReconTodoUiEvent
    data object OnRetryLoadMore : ReconTodoUiEvent
    data class OnItemClicked(val id: String) : ReconTodoUiEvent
    data object OnImportClicked : ReconTodoUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ReconTodoUiEvent
}

sealed interface ReconTodoUiEffect {
    data class NavigateToDetail(val id: String) : ReconTodoUiEffect
    data object NavigateToImport : ReconTodoUiEffect

    /** PERMISSION_DENIED hoặc gói không hỗ trợ cần rời màn (thông báo toàn cục do ErrorHandler lo). */
    data object Close : ReconTodoUiEffect
    data class ShowMessage(@androidx.annotation.StringRes val messageRes: Int) : ReconTodoUiEffect
}

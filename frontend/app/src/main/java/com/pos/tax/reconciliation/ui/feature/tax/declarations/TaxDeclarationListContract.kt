package com.pos.tax.reconciliation.ui.feature.tax.declarations

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.DeclarationItem
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxScope
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError

/** Loại thao tác đang chạy trong bảng "Lập tờ khai": chặn bấm đúp, đổi nút sang trạng thái đang tải. */
enum class NewDeclarationAction { None, Create }

/** Thông báo một lần mà màn chi tiết hiện khi vừa mở (lập mới, tính lại bản nháp hoặc lập bản bổ sung). */
enum class DeclarationNotice(val code: String) {
    CREATED("created"), RECOMPUTED("recomputed"), AMENDED("amended");

    companion object {
        fun fromCode(code: String?): DeclarationNotice? = entries.firstOrNull { it.code == code }
    }
}

/** Lỗi hiển thị ngay trong bảng "Lập tờ khai" (spec mục 6.3). */
sealed interface NewDeclarationError {
    /** 409 TAX_DECLARATION_FINALIZED: kỳ đã chốt; [declarationId] để mở tờ khai đã chốt. */
    data class Finalized(val declarationId: String?) : NewDeclarationError
    /** 409 TAX_DRAFT_EXISTS kèm `details.declaration_id` (có nút "Mở bản nháp"; thiếu id thì chỉ báo lỗi). */
    data class DraftExists(val declarationId: String?) : NewDeclarationError
    data class ProfileRequired(val year: Int) : NewDeclarationError
    /** 422 TAX_DECLARATION_NOT_APPLICABLE, [messageRes] theo `details.reason`. */
    data class NotApplicable(@StringRes val messageRes: Int) : NewDeclarationError
    /** 422 TAX_OUT_OF_SCOPE có `details.reason` (ví dụ FORCED_OVER_3B): năm ngoài phạm vi hỗ trợ. */
    data class ScopeOut(val reason: String?) : NewDeclarationError
    /** 422 TAX_PROFIT_METHOD_UNSUPPORTED: chỉ tính TNCN theo doanh thu. */
    data object ProfitUnsupported : NewDeclarationError
    data class Message(@StringRes val messageRes: Int) : NewDeclarationError
}

/** Bảng đáy "Lập tờ khai". Quý: 1..4; null = chưa chọn. */
data class NewDeclarationSheetState(
    val year: Int,
    val type: TaxPeriodType? = null,
    val quarter: Int? = null,
    val action: NewDeclarationAction = NewDeclarationAction.None,
    val error: NewDeclarationError? = null
) {
    /** Đã chọn đủ để gửi: loại tờ khai, và quý nếu là tờ khai quý. */
    val isComplete: Boolean
        get() = type != null && (type != TaxPeriodType.QUARTER || quarter != null)

    val isBusy: Boolean get() = action != NewDeclarationAction.None

    /** Số kỳ gửi lên: 1..4 cho quý, 0 cho hai loại năm. */
    val periodNo: Int get() = if (type == TaxPeriodType.QUARTER) quarter ?: 0 else 0
}

data class TaxDeclarationListUiState(
    val year: Int = TaxPeriodRules.FIRST_YEAR,
    val years: List<Int> = listOf(TaxPeriodRules.FIRST_YEAR),
    val today: VnDate = VnDate(TaxPeriodRules.FIRST_YEAR, 1, 1),
    val typeFilter: TaxPeriodType? = null,
    val statusFilter: DeclarationStatus? = null,
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val items: List<DeclarationItem> = emptyList(),
    /** Id của các bản cũ (có bản bổ sung mới hơn cùng kỳ trong danh sách đã tải). */
    val supersededIds: Set<String> = emptySet(),
    val nextCursor: String? = null,
    /** Đã có ít nhất một phản hồi thành công cho bộ lọc hiện tại (để phân biệt "chưa tải" và "rỗng"). */
    val loaded: Boolean = false,
    val isLoading: Boolean = false,
    /** Kéo xuống làm mới khi đã có danh sách: giữ dòng cũ, chỉ hiện chỉ báo kéo. */
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: TaxLoadError? = null,
    val loadMoreError: Boolean = false,
    val sheet: NewDeclarationSheetState? = null,
    /** Bảng chọn bộ lọc đang mở (loại hoặc trạng thái); null = đóng. */
    val filterSheet: FilterKind? = null,
    /** Phạm vi hỗ trợ theo năm, lấy từ tổng quan thuế; năm chưa tải dùng [TaxScope.DEFAULT]. */
    val scopeByYear: Map<Int, TaxScope> = emptyMap()
) {
    fun scopeOf(year: Int): TaxScope = scopeByYear[year] ?: TaxScope.DEFAULT

    /** Nút đáy ẩn ở trạng thái rỗng chưa lọc khi đã có nút "Lập tờ khai đầu tiên" giữa màn (người chỉ xem vẫn có "Xem thử"). */
    val showBottomBar: Boolean get() = canView && !(canManage && isEmptyUnfiltered)

    /** Số tờ khai quá hạn trong danh sách đã tải. */
    fun overdueCount(): Int = items.count { it.isOverdue(today) }

    val canView: Boolean get() = access.canView
    val canManage: Boolean get() = access.canManage
    val isReadOnly: Boolean get() = access.isReadOnly
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    val writeEnabled: Boolean get() = canManage && !isReadOnly && isOnline

    val hasFilter: Boolean get() = typeFilter != null || statusFilter != null

    /** Nút đáy: người quản lý mở bảng "Lập tờ khai" (cần ghi); người chỉ xem chỉ "Xem thử" (cần mạng). */
    val bottomButtonEnabled: Boolean get() = if (canManage) writeEnabled else isOnline

    val isEmptyUnfiltered: Boolean get() = loaded && items.isEmpty() && !hasFilter
    val isEmptyFiltered: Boolean get() = loaded && items.isEmpty() && hasFilter
}

/** Hai bảng chọn bộ lọc gọn của S3. */
enum class FilterKind { TYPE, STATUS }

/** Sự kiện của bảng "Lập tờ khai" (S3b), do [NewDeclarationSheetController] xử lý. */
sealed interface SheetEvent {
    data object Open : SheetEvent
    data object Dismiss : SheetEvent
    data class YearSelected(val year: Int) : SheetEvent
    data class TypeSelected(val type: TaxPeriodType) : SheetEvent
    data class QuarterSelected(val quarter: Int) : SheetEvent
    data object Create : SheetEvent
    data object Preview : SheetEvent
    data class OpenDeclaration(val declarationId: String) : SheetEvent
    data class OpenProfile(val year: Int) : SheetEvent
}

sealed interface TaxDeclarationListUiEvent {
    data object OnScreenResumed : TaxDeclarationListUiEvent
    data object OnRetry : TaxDeclarationListUiEvent
    data object OnRefresh : TaxDeclarationListUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxDeclarationListUiEvent
    data class OnYearSelected(val year: Int) : TaxDeclarationListUiEvent
    data class OnTypeSelected(val type: TaxPeriodType?) : TaxDeclarationListUiEvent
    data class OnStatusSelected(val status: DeclarationStatus?) : TaxDeclarationListUiEvent
    data object OnClearFilters : TaxDeclarationListUiEvent
    data class OnOpenFilterSheet(val kind: FilterKind) : TaxDeclarationListUiEvent
    data object OnDismissFilterSheet : TaxDeclarationListUiEvent
    data object OnLoadMore : TaxDeclarationListUiEvent
    data object OnRetryLoadMore : TaxDeclarationListUiEvent
    data class OnOpenItem(val item: DeclarationItem) : TaxDeclarationListUiEvent
    data class OnSheet(val event: SheetEvent) : TaxDeclarationListUiEvent
}

sealed interface TaxDeclarationListUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : TaxDeclarationListUiEffect
    data class NavigateToDeclaration(val declarationId: String, val notice: DeclarationNotice? = null) : TaxDeclarationListUiEffect
    data class NavigateToPreview(val year: Int, val type: TaxPeriodType, val periodNo: Int) : TaxDeclarationListUiEffect
    data class NavigateToProfile(val year: Int) : TaxDeclarationListUiEffect
}

/**
 * Bản cũ: có bản bổ sung mới hơn cùng kỳ (cùng năm, loại, số kỳ) trong danh sách đã tải, hoặc máy chủ báo
 * `is_latest = false`. Chỉ xét các dòng đã có id.
 */
fun supersededIdsOf(items: List<DeclarationItem>): Set<String> {
    val latestAmendment = items.filter { it.id != null }
        .groupBy { Triple(it.taxYear, it.periodType, it.periodNo) }
        .mapValues { (_, group) -> group.maxOf { it.amendmentNo ?: 0 } }
    return items.mapNotNull { item ->
        val id = item.id ?: return@mapNotNull null
        val latest = latestAmendment[Triple(item.taxYear, item.periodType, item.periodNo)] ?: 0
        if (item.isLatest == false || (item.amendmentNo ?: 0) < latest) id else null
    }.toSet()
}

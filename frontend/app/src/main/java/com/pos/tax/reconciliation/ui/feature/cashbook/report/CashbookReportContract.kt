package com.pos.tax.reconciliation.ui.feature.cashbook.report

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookReport
import com.pos.tax.reconciliation.domain.model.cashbook.ReportLine
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState

enum class ReportPeriod { TODAY, THIS_MONTH, LAST_MONTH, CUSTOM }

enum class ReportSheet { PERIOD, ACCOUNT }

/** Quy tắc kỳ báo cáo (C-12, BR-M9-35): tối đa 366 ngày, "Đến" không trước "Từ". Thuần Kotlin để kiểm thử. */
object ReportPeriodRules {
    const val MAX_DAYS = 366L

    /** Mã chuỗi lỗi nếu kỳ không hợp lệ, null nếu hợp lệ. */
    @StringRes
    fun validate(from: VnDate?, to: VnDate?): Int? {
        if (from == null || to == null) return R.string.m9_rpt_period_err_order
        if (to < from) return R.string.m9_rpt_period_err_order
        if (VnDate.inclusiveDays(from, to) > MAX_DAYS) return R.string.m9_rpt_period_err_range
        return null
    }

    /** Ngày "Đến" xa nhất chọn được cho một ngày "Từ" (kỳ vẫn tối đa 366 ngày) và không quá hôm nay. */
    fun latestTo(from: VnDate, today: VnDate): VnDate {
        val cap = from.plusDays(MAX_DAYS - 1)
        return if (cap < today) cap else today
    }

    fun range(period: ReportPeriod, today: VnDate): Pair<VnDate, VnDate>? = when (period) {
        ReportPeriod.TODAY -> today to today
        ReportPeriod.THIS_MONTH -> today.firstOfMonth() to today
        ReportPeriod.LAST_MONTH -> today.firstOfPreviousMonth() to today.lastOfPreviousMonth()
        ReportPeriod.CUSTOM -> null
    }
}

data class CashbookReportUiState(
    /** Ẩn ngay từ đầu với người không đủ quyền: không gọi API (BR-M9-34, D-5). */
    val noPermission: Boolean = false,
    /** null = tất cả tài khoản. */
    val accountId: String? = null,
    val accounts: List<CashbookAccountOption> = emptyList(),
    val accountsState: LoadState = LoadState.Loading,
    val period: ReportPeriod = ReportPeriod.THIS_MONTH,
    val from: VnDate = VnDate(1970, 1, 1),
    val to: VnDate = VnDate(1970, 1, 1),
    /** Bốn thẻ và breakdown lấy nguyên từ máy chủ ở trang đầu, không tự tính lại. */
    val report: CashbookReport? = null,
    val lines: List<ReportLine> = emptyList(),
    val nextCursor: String? = null,
    val total: Long? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    @StringRes val loadErrorRes: Int? = null,
    val loadMoreError: Boolean = false,
    val sheet: ReportSheet? = null,
    val draftFrom: VnDate? = null,
    val draftTo: VnDate? = null,
    @StringRes val periodError: Int? = null,
    val breakdownExpanded: Boolean = false,
    val isOnline: Boolean = true,
    val today: VnDate = VnDate(1970, 1, 1)
) {
    /** "Số dư sau" chỉ hiện khi xem một tài khoản (số dư chạy theo từng tài khoản). */
    val showBalanceAfter: Boolean get() = accountId != null

    val showTransferNote: Boolean
        get() = accountId == null && report?.breakdown?.any { it.txnType.startsWith("TRANSFER") } == true

    val isEmptyPeriod: Boolean get() = report != null && lines.isEmpty()
}

sealed interface CashbookReportUiEvent {
    data object OnScreenResumed : CashbookReportUiEvent
    data object OnRetry : CashbookReportUiEvent
    data class OnAccountSelected(val accountId: String?) : CashbookReportUiEvent
    data class OnPeriodSelected(val period: ReportPeriod) : CashbookReportUiEvent
    data class OnDraftFromChanged(val date: VnDate) : CashbookReportUiEvent
    data class OnDraftToChanged(val date: VnDate) : CashbookReportUiEvent
    data object OnApplyCustomRange : CashbookReportUiEvent
    data class OnOpenSheet(val sheet: ReportSheet) : CashbookReportUiEvent
    data object OnDismissSheet : CashbookReportUiEvent
    data object OnToggleBreakdown : CashbookReportUiEvent
    data object OnLoadMore : CashbookReportUiEvent
    data object OnRetryLoadMore : CashbookReportUiEvent
    data object OnRetryAccounts : CashbookReportUiEvent
    data class OnConnectivityChanged(val online: Boolean) : CashbookReportUiEvent
}

sealed interface CashbookReportUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : CashbookReportUiEffect
}

/** Kỳ và tài khoản đang xem, lưu trong SavedStateHandle để sống sót khi tiến trình bị thu hồi. */
@kotlinx.parcelize.Parcelize
data class ReportQuery(
    val period: ReportPeriod,
    val from: VnDate,
    val to: VnDate,
    val accountId: String?
) : android.os.Parcelable

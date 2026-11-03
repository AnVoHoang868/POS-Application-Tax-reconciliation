package com.pos.tax.reconciliation.ui.feature.reconciliation.common

import android.os.Parcelable
import com.pos.tax.reconciliation.core.util.VnDate
import kotlinx.parcelize.Parcelize

/** Kỳ lọc của tổng quan và danh sách. Mặc định "Tất cả" để không giấu việc cũ chưa xử lý (đã chốt, Q-M10-14). */
enum class ReconPeriod { ALL, THIS_MONTH, LAST_30_DAYS, CUSTOM }

/** Kỳ đã chọn. Mọi mốc ngày tính theo giờ Việt Nam. Giữ qua xoay màn hình và thu hồi tiến trình. */
@Parcelize
data class PeriodFilter(
    val period: ReconPeriod = ReconPeriod.ALL,
    val customFrom: VnDate? = null,
    val customTo: VnDate? = null
) : Parcelable {
    val isDefault: Boolean get() = period == ReconPeriod.ALL

    /** Khoảng ngày (từ, đến) gồm cả hai đầu; null = không giới hạn. */
    fun range(today: VnDate): Pair<VnDate?, VnDate?> = when (period) {
        ReconPeriod.ALL -> null to null
        ReconPeriod.THIS_MONTH -> today.firstOfMonth() to today
        ReconPeriod.LAST_30_DAYS -> today.plusDays(-29) to today
        ReconPeriod.CUSTOM -> customFrom to customTo
    }

    fun fromIso(today: VnDate): String? = range(today).first?.toIso()
    fun toIso(today: VnDate): String? = range(today).second?.toIso()
}

/** Bản nháp trong bảng "Chọn khoảng ngày": "Đến" không được trước "Từ". */
@Parcelize
data class PeriodDraft(
    val from: VnDate? = null,
    val to: VnDate? = null,
    val orderError: Boolean = false
) : Parcelable {
    /** Chọn "Từ" sau "Đến" thì "Đến" tự bằng "Từ". */
    fun withFrom(date: VnDate): PeriodDraft {
        val currentTo = to
        return if (currentTo != null && currentTo < date) PeriodDraft(date, date, false) else PeriodDraft(date, currentTo, false)
    }

    fun withTo(date: VnDate): PeriodDraft {
        val currentFrom = from
        return if (currentFrom != null && date < currentFrom) PeriodDraft(currentFrom, date, true) else PeriodDraft(currentFrom, date, false)
    }

    val canApply: Boolean get() = from != null && to != null && !orderError
}

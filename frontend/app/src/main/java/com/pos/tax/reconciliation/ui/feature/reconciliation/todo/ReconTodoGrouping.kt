package com.pos.tax.reconciliation.ui.feature.reconciliation.todo

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconListItem

/** Một hàng của danh sách S3: tiêu đề ngày hoặc một giao dịch. */
sealed interface TodoRow {
    /** [date] null khi không đọc được thời điểm giao dịch. */
    data class Header(val date: VnDate?) : TodoRow
    data class Item(val item: ReconListItem) : TodoRow
}

/** Cách gọi tên một ngày trong tiêu đề nhóm. */
enum class DayLabel { TODAY, YESTERDAY, DATE }

/** Nhóm danh sách theo ngày giao dịch (giờ Việt Nam) và gọi tên ngày. Thuần Kotlin. */
object TodoGrouping {

    /** Giữ thứ tự máy chủ (mới nhất trước); mỗi dãy liên tiếp cùng ngày có một tiêu đề. */
    fun rows(items: List<ReconListItem>): List<TodoRow> {
        val rows = ArrayList<TodoRow>(items.size + 8)
        var currentDate: VnDate? = null
        var first = true
        for (item in items) {
            val date = VnTime.dateOf(item.txn.transactionTimeIso)
            if (first || date != currentDate) {
                rows += TodoRow.Header(date)
                currentDate = date
                first = false
            }
            rows += TodoRow.Item(item)
        }
        return rows
    }

    fun label(date: VnDate?, today: VnDate): DayLabel = when (date) {
        null -> DayLabel.DATE
        today -> DayLabel.TODAY
        today.plusDays(-1) -> DayLabel.YESTERDAY
        else -> DayLabel.DATE
    }
}

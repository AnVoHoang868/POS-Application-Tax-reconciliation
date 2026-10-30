package com.pos.tax.reconciliation.ui.feature.cashbook.list

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType

/** Vị trí của một hàng trong thẻ chung của ngày: quyết định bo góc (đầu bo trên, cuối bo dưới). */
enum class GroupPosition { Only, First, Middle, Last }

/** Tổng chi và tổng thu khác trong một ngày, không tính phiếu đã hủy. */
data class DayTotals(val expense: Long, val income: Long)

/** Một dòng của danh sách phiếu: tiêu đề ngày (dính đỉnh) hoặc một phiếu. */
sealed interface ListRow {
    /** [totals] null khi nhóm có thể còn phiếu ở trang sau (nhóm cuối khi còn `nextCursor`): không hiện số sai. */
    data class Day(val date: VnDate?, val totals: DayTotals?, val key: String) : ListRow

    data class Item(val expense: Expense, val position: GroupPosition) : ListRow
}

/**
 * Nhóm phiếu theo ngày giờ Việt Nam (theo thứ tự máy chủ trả), tính vị trí trong nhóm và tổng ngày.
 * Chỉ nhóm đã đủ dữ liệu mới có tổng: nhóm cuối bị bỏ tổng khi [hasMore] (còn trang sau).
 * Khóa tiêu đề theo ngày (`d_yyyy-MM-dd`), phiếu không có ngày hợp lệ gom vào một nhóm `d_none`.
 */
fun buildRows(items: List<Expense>, hasMore: Boolean): List<ListRow> {
    if (items.isEmpty()) return emptyList()
    val groups = ArrayList<Pair<VnDate?, MutableList<Expense>>>()
    items.forEach { e ->
        val day = VnTime.dateOf(e.expenseTime)
        val last = groups.lastOrNull()
        if (last != null && last.first == day) last.second += e else groups += day to mutableListOf(e)
    }
    val out = ArrayList<ListRow>(items.size + groups.size)
    groups.forEachIndexed { index, (day, list) ->
        val complete = !(hasMore && index == groups.lastIndex)
        val totals = if (complete) dayTotals(list) else null
        out += ListRow.Day(day, totals, "d_${day?.toIso() ?: "none"}")
        list.forEachIndexed { i, e ->
            val position = when {
                list.size == 1 -> GroupPosition.Only
                i == 0 -> GroupPosition.First
                i == list.lastIndex -> GroupPosition.Last
                else -> GroupPosition.Middle
            }
            out += ListRow.Item(e, position)
        }
    }
    return out
}

internal fun dayTotals(list: List<Expense>): DayTotals {
    var expense = 0L
    var income = 0L
    list.filterNot { it.isVoided }.forEach { if (it.type == ExpenseType.EXPENSE) expense += it.amount else income += it.amount }
    return DayTotals(expense, income)
}

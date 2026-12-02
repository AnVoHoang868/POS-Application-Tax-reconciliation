package com.pos.tax.reconciliation.ui.feature.notifications

import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import java.util.Calendar
import java.util.TimeZone

private val VN_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

/** Nhóm theo ngày giờ Việt Nam. */
enum class DayGroup { Today, Yesterday, Earlier }

/** Một dòng của danh sách đã nhóm: tiêu đề nhóm hoặc một thông báo. */
sealed interface NotificationRow {
    data class Header(val group: DayGroup) : NotificationRow
    data class Item(val notification: AppNotification) : NotificationRow
}

/** Ngày giờ Việt Nam của một mốc, quy về số ngày kể từ epoch (để so sánh "hôm nay", "hôm qua"). */
private fun vnEpochDay(millis: Long): Long {
    val cal = Calendar.getInstance(VN_ZONE).apply { timeInMillis = millis }
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
    }
    return utc.timeInMillis / 86_400_000L
}

fun dayGroupOf(createdAtIso: String, nowMillis: Long): DayGroup {
    val created = IsoDate.toMillis(createdAtIso) ?: return DayGroup.Earlier
    return when (vnEpochDay(nowMillis) - vnEpochDay(created)) {
        0L -> DayGroup.Today
        1L -> DayGroup.Yesterday
        else -> DayGroup.Earlier
    }
}

/** Chèn tiêu đề nhóm trước nhóm đầu tiên của mỗi ngày; giữ nguyên thứ tự (mới nhất trước) của máy chủ. */
fun groupByDay(items: List<AppNotification>, nowMillis: Long): List<NotificationRow> {
    val rows = ArrayList<NotificationRow>(items.size + 3)
    var last: DayGroup? = null
    for (n in items) {
        val group = dayGroupOf(n.createdAt, nowMillis)
        if (group != last) {
            rows += NotificationRow.Header(group)
            last = group
        }
        rows += NotificationRow.Item(n)
    }
    return rows
}

/** Thời gian hiển thị trên một thông báo. */
sealed interface RelativeTime {
    data object JustNow : RelativeTime
    data class Minutes(val value: Int) : RelativeTime
    data class Hours(val value: Int) : RelativeTime

    /** Từ 24 giờ trở lên (hoặc không đọc được giờ): hiện ngày giờ đầy đủ. */
    data class Absolute(val text: String) : RelativeTime
}

fun relativeTime(createdAtIso: String, nowMillis: Long): RelativeTime {
    val created = IsoDate.toMillis(createdAtIso) ?: return RelativeTime.Absolute(createdAtIso)
    val minutes = ((nowMillis - created) / 60_000L).coerceAtLeast(0).toInt()
    return when {
        minutes < 1 -> RelativeTime.JustNow
        minutes < 60 -> RelativeTime.Minutes(minutes)
        minutes < 24 * 60 -> RelativeTime.Hours(minutes / 60)
        else -> RelativeTime.Absolute(IsoDate.formatDateTime(createdAtIso))
    }
}

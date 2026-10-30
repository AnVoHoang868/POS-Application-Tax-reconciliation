package com.pos.tax.reconciliation.core.util

import java.util.Locale

/**
 * Ngày lịch theo giờ Việt Nam (UTC+7, không có giờ mùa hè). Thuần Kotlin, không dùng java.time vì minSdk 24.
 * Mọi mốc "hôm nay", "30 ngày trước", "tháng này" của M9 tính theo giờ Việt Nam, không theo múi giờ máy.
 */
@kotlinx.parcelize.Parcelize
data class VnDate(val year: Int, val month: Int, val day: Int) : Comparable<VnDate>, android.os.Parcelable {

    /** Số ngày kể từ 1970-01-01 (có thể âm). */
    val epochDay: Long get() = daysFromCivil(year, month, day)

    /** "yyyy-MM-dd", dạng tham số `from`/`to` của API. */
    fun toIso(): String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    /** "dd/MM/yyyy" để hiển thị. */
    fun toDisplay(): String = String.format(Locale.US, "%02d/%02d/%04d", day, month, year)

    fun plusDays(days: Long): VnDate = fromEpochDay(epochDay + days)

    /** Thời điểm 00:00:00 giờ Việt Nam của ngày này, dạng epoch mili giây. */
    fun startMillis(): Long = epochDay * DAY_MS - OFFSET_MS

    /** Mốc ngày của Material DatePicker: 00:00 UTC của chính ngày này. */
    fun toPickerMillis(): Long = epochDay * DAY_MS

    fun firstOfMonth(): VnDate = VnDate(year, month, 1)

    fun firstOfPreviousMonth(): VnDate =
        if (month == 1) VnDate(year - 1, 12, 1) else VnDate(year, month - 1, 1)

    fun lastOfPreviousMonth(): VnDate = firstOfMonth().plusDays(-1)

    override fun compareTo(other: VnDate): Int = epochDay.compareTo(other.epochDay)

    companion object {
        const val DAY_MS = 86_400_000L
        const val OFFSET_MS = 7 * 3_600_000L

        fun fromEpochDay(epochDay: Long): VnDate {
            // Thuật toán civil_from_days (H. Hinnant).
            val z = epochDay + 719468
            val era = (if (z >= 0) z else z - 146096) / 146097
            val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val y = yoe + era * 400
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
            val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
            return VnDate((if (m <= 2) y + 1 else y).toInt(), m, d)
        }

        private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
            val y = (if (month <= 2) year - 1 else year).toLong()
            val era = (if (y >= 0) y else y - 399) / 400
            val yoe = y - era * 400
            val mp = (if (month > 2) month - 3 else month + 9).toLong()
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146097 + doe - 719468
        }

        /** Ngày giờ Việt Nam của một thời điểm epoch. */
        fun fromMillis(epochMillis: Long): VnDate =
            fromEpochDay(Math.floorDiv(epochMillis + OFFSET_MS, DAY_MS))

        /** Ngày được chọn trong Material DatePicker (mốc 00:00 UTC). */
        fun fromPickerMillis(pickerMillis: Long): VnDate = fromEpochDay(Math.floorDiv(pickerMillis, DAY_MS))

        /** Đọc "yyyy-MM-dd"; null nếu sai định dạng hoặc ngày không có thật. */
        fun parse(iso: String?): VnDate? {
            val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").matchEntire(iso?.trim().orEmpty()) ?: return null
            val date = VnDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            return date.takeIf { fromEpochDay(it.epochDay) == it }
        }

        /** Số ngày bao gồm cả hai đầu: from = to cho 1. */
        fun inclusiveDays(from: VnDate, to: VnDate): Long = to.epochDay - from.epochDay + 1
    }
}

/** Hiển thị thời điểm theo giờ Việt Nam. */
object VnTime {
    /** "HH:mm" giờ Việt Nam của một chuỗi ISO-8601; rỗng nếu không đọc được. */
    fun formatTime(iso: String?): String {
        val millis = IsoDate.toMillis(iso) ?: return ""
        val minuteOfDay = Math.floorMod(millis + VnDate.OFFSET_MS, VnDate.DAY_MS) / 60_000L
        return String.format(Locale.US, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)
    }

    /** "dd/MM/yyyy HH:mm" giờ Việt Nam. */
    fun formatDateTime(iso: String?): String {
        val date = dateOf(iso) ?: return ""
        return "${date.toDisplay()} ${formatTime(iso)}"
    }

    fun dateOf(iso: String?): VnDate? = IsoDate.toMillis(iso)?.let { VnDate.fromMillis(it) }

    /** "dd/MM/yyyy HH:mm" giờ Việt Nam của một thời điểm epoch. */
    fun formatDateTimeMillis(epochMillis: Long): String = formatDateTime(IsoDate.fromMillis(epochMillis))
}

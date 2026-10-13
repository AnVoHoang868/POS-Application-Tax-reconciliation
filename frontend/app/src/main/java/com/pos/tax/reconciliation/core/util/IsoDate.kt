package com.pos.tax.reconciliation.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Đổi chuỗi ngày giờ ISO-8601 của máy chủ (UTC hoặc có múi giờ) sang giờ địa phương; thuần Kotlin để kiểm thử. */
object IsoDate {
    private val ISO_PARSE = Regex(
        "^(\\d{4})-(\\d{2})-(\\d{2})[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d+)?(Z|[+-]\\d{2}:?\\d{2})?$"
    )

    /** Chuỗi ISO sang mili giây epoch; null nếu không đọc được. Không có múi giờ thì coi là UTC. */
    fun toMillis(iso: String?): Long? {
        val m = ISO_PARSE.matchEntire(iso?.trim().orEmpty()) ?: return null
        val (y, mo, d, h, mi) = m.groupValues.subList(1, 6)
        val sec = m.groupValues[6].ifEmpty { "0" }
        val offset = m.groupValues[7]
        val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(y.toInt(), mo.toInt() - 1, d.toInt(), h.toInt(), mi.toInt(), sec.toInt())
        }
        var millis = cal.timeInMillis
        if (offset.isNotEmpty() && offset != "Z") {
            val sign = if (offset[0] == '-') -1 else 1
            val digits = offset.substring(1).replace(":", "")
            val offMin = digits.substring(0, 2).toInt() * 60 + digits.substring(2, 4).toInt()
            millis -= sign * offMin * 60_000L
        }
        return millis
    }

    /** Mili giây epoch sang chuỗi ISO UTC dạng "2026-10-13T00:00:00Z". */
    fun fromMillis(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(millis))

    fun formatDate(iso: String?): String = format(iso, "dd/MM/yyyy")

    fun formatDateTime(iso: String?): String = format(iso, "dd/MM/yyyy HH:mm")

    private fun format(iso: String?, pattern: String): String {
        val millis = toMillis(iso) ?: return ""
        return SimpleDateFormat(pattern, Locale("vi", "VN")).format(Date(millis))
    }

    // ---- Chọn ngày: DatePicker của Material trả về 00:00 UTC của ngày được chọn (gọi là "mốc ngày").

    /** Ngày (theo giờ máy) của một thời điểm ISO, dưới dạng mốc ngày của DatePicker. */
    fun toPickerMillis(iso: String?): Long? {
        val millis = toMillis(iso) ?: return null
        val local = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        return java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(java.util.Calendar.YEAR), local.get(java.util.Calendar.MONTH), local.get(java.util.Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }

    /** 00:00:00 giờ máy của ngày được chọn, dạng ISO UTC. Dùng cho ngày bắt đầu. */
    fun startOfPickedDay(pickerMillis: Long): String = fromMillis(localDay(pickerMillis, endOfDay = false))

    /** 23:59:59 giờ máy của ngày được chọn, dạng ISO UTC. Dùng cho ngày kết thúc (gồm cả ngày đó). */
    fun endOfPickedDay(pickerMillis: Long): String = fromMillis(localDay(pickerMillis, endOfDay = true))

    /** Hiển thị mốc ngày của DatePicker dạng dd/MM/yyyy (không đổi múi giờ). */
    fun formatPickerDate(pickerMillis: Long?): String {
        if (pickerMillis == null) return ""
        return SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN")).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(pickerMillis))
    }

    private fun localDay(pickerMillis: Long, endOfDay: Boolean): Long {
        val utc = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = pickerMillis }
        return java.util.Calendar.getInstance().apply {
            clear()
            set(
                utc.get(java.util.Calendar.YEAR), utc.get(java.util.Calendar.MONTH), utc.get(java.util.Calendar.DAY_OF_MONTH),
                if (endOfDay) 23 else 0, if (endOfDay) 59 else 0, if (endOfDay) 59 else 0
            )
        }.timeInMillis
    }
}

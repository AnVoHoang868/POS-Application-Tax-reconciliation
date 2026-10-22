package com.pos.tax.reconciliation.ui.feature.imports.form

import com.pos.tax.reconciliation.core.util.IsoDate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Đổi qua lại giữa "mốc ngày" của DatePicker (00:00 UTC) và chuỗi yyyy-MM-dd gửi máy chủ. */
internal object ImportDates {
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000
    /** Máy chủ chỉ nhận phiếu nhập lùi tối đa 30 ngày. */
    const val MAX_BACKDATE_DAYS = 30

    private fun formatter() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    fun toIsoDate(pickerMillis: Long): String = formatter().format(java.util.Date(pickerMillis))

    fun fromIsoDate(date: String?): Long? =
        date?.takeIf { it.length >= 10 }?.let { runCatching { formatter().parse(it.take(10))?.time }.getOrNull() }

    /** Mốc ngày của hôm nay theo giờ máy. */
    fun todayPickerMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        requireNotNull(IsoDate.toPickerMillis(IsoDate.fromMillis(nowMillis)))

    fun isBeforeToday(pickerMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean =
        pickerMillis < todayPickerMillis(nowMillis)

    fun isAfterToday(pickerMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean =
        pickerMillis > todayPickerMillis(nowMillis)

    fun isTooOld(pickerMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean =
        pickerMillis < todayPickerMillis(nowMillis) - MAX_BACKDATE_DAYS * DAY_MILLIS
}

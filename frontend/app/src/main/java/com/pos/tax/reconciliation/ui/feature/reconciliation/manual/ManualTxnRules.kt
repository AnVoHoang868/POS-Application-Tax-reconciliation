package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.TextInput
import com.pos.tax.reconciliation.core.util.VnDate
import java.util.Locale

/** Kết quả kiểm thời điểm giao dịch nhập tay. */
enum class TimeCheck { OK, TOO_OLD, FUTURE }

/**
 * Quy tắc nhập tay một giao dịch ngân hàng (m10-spec 5.9, 7.6.2, Q-M10-22). Thuần Kotlin để kiểm thử. Máy chủ kiểm lại
 * tất cả; đây chỉ là kiểm sớm để người dùng sửa tại chỗ.
 */
object ManualTxnRules {
    /** Giao diện giới hạn nội dung 500 ký tự (máy chủ nhận tới 1.000). */
    const val MAX_DESCRIPTION = 500
    const val MAX_SOURCE_ID = 255
    const val MAX_NAME = 255

    /** Máy chủ chỉ nhận tài khoản đối tác là chữ số, tối đa 30. */
    const val MAX_COUNTERPARTY_ACCOUNT = 30

    /** Hiện bộ đếm ký tự nội dung từ ngưỡng này. */
    const val DESCRIPTION_COUNTER_FROM = 400

    /** Cho phép lệch đồng hồ: không quá `now + 5 phút` (Q-M10-22). */
    const val FUTURE_TOLERANCE_MS = 5 * 60_000L

    /** 2020-01-01 giờ Việt Nam. */
    val MIN_DATE = VnDate(2020, 1, 1)
    val MIN_TIME_MILLIS: Long = MIN_DATE.startMillis()

    /** Số tiền: chỉ chữ số, bỏ số 0 đầu, tối đa 14 chữ số; không dấu trừ, không thập phân (như thu chi M9). */
    fun sanitizeAmount(raw: String): String = MoneyInput.sanitize(raw)

    /** Nội dung chuyển khoản: một dòng logic, bỏ ký tự điều khiển và xuống dòng, tối đa [MAX_DESCRIPTION]. */
    fun sanitizeDescription(raw: String): String =
        raw.filter { !Character.isISOControl(it) }.take(MAX_DESCRIPTION)

    /** Mã giao dịch nguồn: bỏ mọi khoảng trắng và ký tự điều khiển (máy chủ cũng bỏ khoảng trắng), tối đa [MAX_SOURCE_ID]. */
    fun sanitizeSourceId(raw: String): String =
        raw.filter { !it.isWhitespace() && !Character.isISOControl(it) }.take(MAX_SOURCE_ID)

    fun sanitizeCounterpartyName(raw: String): String = TextInput.sanitizeSingleLine(raw, MAX_NAME)

    /** Tài khoản đối tác: chỉ chữ số ASCII, tối đa [MAX_COUNTERPARTY_ACCOUNT]. */
    fun sanitizeCounterpartyAccount(raw: String): String =
        raw.filter { it in '0'..'9' }.take(MAX_COUNTERPARTY_ACCOUNT)

    /** Thời điểm hợp lệ trong [2020-01-01 giờ Việt Nam, [nowMillis] + 5 phút]. */
    fun checkTime(timeMillis: Long, nowMillis: Long): TimeCheck = when {
        timeMillis < MIN_TIME_MILLIS -> TimeCheck.TOO_OLD
        timeMillis > nowMillis + FUTURE_TOLERANCE_MS -> TimeCheck.FUTURE
        else -> TimeCheck.OK
    }

    /** Ngày lớn nhất chọn được trong bộ chọn ngày (ngày của `now + 5 phút`, giờ Việt Nam). */
    fun maxPickableDate(nowMillis: Long): VnDate = VnDate.fromMillis(nowMillis + FUTURE_TOLERANCE_MS)

    /**
     * `transaction_time` gửi lên: ISO-8601 giờ Việt Nam có offset ("2026-11-03T14:05:09+07:00"). Cùng một thời điểm luôn ra
     * cùng một chuỗi nên gửi lại cùng payload là gửi lại đúng nội dung (BR-M10-30).
     */
    fun toIsoVn(epochMillis: Long): String {
        val date = VnDate.fromMillis(epochMillis)
        val secondOfDay = Math.floorMod(epochMillis + VnDate.OFFSET_MS, VnDate.DAY_MS) / 1000L
        return String.format(
            Locale.US, "%sT%02d:%02d:%02d+07:00",
            date.toIso(), secondOfDay / 3600, (secondOfDay % 3600) / 60, secondOfDay % 60
        )
    }

    /** Nội dung khi gửi: cắt hai đầu, rỗng thì null. */
    fun descriptionForSubmit(value: String): String? = TextInput.trimmedOrNull(value)

    fun sourceIdForSubmit(value: String): String? = sanitizeSourceId(value).ifEmpty { null }

    fun nameForSubmit(value: String): String? = TextInput.normalizeForSubmit(value)

    fun counterpartyAccountForSubmit(value: String): String? = sanitizeCounterpartyAccount(value).ifEmpty { null }
}

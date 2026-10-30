package com.pos.tax.reconciliation.ui.feature.warranty

/**
 * Ràng buộc nhập ô tìm (m6-spec BR-M6-08, design 4.1): loại ký tự điều khiển, bidi và vô hình khi gõ hoặc dán,
 * giới hạn 100 ký tự, cắt khoảng trắng Unicode khi gửi. Hàm thuần, không phụ thuộc Android.
 */
object WarrantyInput {
    const val MAX_LENGTH = 100
    const val COUNTER_FROM = 90

    private fun isForbidden(c: Char): Boolean {
        val code = c.code
        return code in 0x00..0x1F || code in 0x7F..0x9F || code in 0x200B..0x200F ||
            code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0xFEFF
    }

    private fun isSpace(c: Char): Boolean = c.isWhitespace() || c == ' ' || c == ' ' || c == ' '

    fun hasForbidden(raw: String): Boolean = raw.any { isForbidden(it) }

    fun stripForbidden(raw: String): String = raw.filterNot { isForbidden(it) }

    /** Kết quả lọc khi gõ/dán: [text] đã bỏ ký tự cấm và cắt còn 100; [cut] = true khi bị cắt vì quá dài. */
    data class Typed(val text: String, val cut: Boolean)

    fun sanitizeTyped(raw: String): Typed {
        val clean = stripForbidden(raw)
        return if (clean.length > MAX_LENGTH) Typed(clean.take(MAX_LENGTH), true) else Typed(clean, false)
    }

    /** Bản gửi đi: cắt khoảng trắng đầu cuối (kể cả khoảng trắng Unicode); khoảng trắng bên trong giữ nguyên. */
    fun forSend(text: String): String = text.dropWhile { isSpace(it) }.dropLastWhile { isSpace(it) }

    fun canSearch(text: String): Boolean = forSend(text).isNotEmpty()

    fun showCounter(text: String): Boolean = text.length >= COUNTER_FROM

    /** Mã quét: hợp lệ thì tìm ngay; có ký tự cấm hoặc quá dài thì không tự gửi, điền bản đã lọc và báo lỗi (AC-M6-59). */
    sealed interface Scan {
        data class Valid(val code: String) : Scan
        data class Invalid(val filtered: String) : Scan
    }

    fun evaluateScan(raw: String): Scan {
        val trimmed = forSend(raw)
        if (trimmed.isEmpty()) return Scan.Invalid("")
        return if (hasForbidden(trimmed) || trimmed.length > MAX_LENGTH) {
            Scan.Invalid(forSend(stripForbidden(trimmed)).take(MAX_LENGTH))
        } else Scan.Valid(trimmed)
    }
}

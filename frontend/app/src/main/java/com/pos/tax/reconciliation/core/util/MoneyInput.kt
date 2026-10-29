package com.pos.tax.reconciliation.core.util

/** Quy tắc nhập số tiền VNĐ của thu chi (BR-M9-11): nguyên, không âm, không thập phân, tối đa 14 chữ số. */
object MoneyInput {
    const val MAX_DIGITS = 14
    const val MIN_AMOUNT = 1L
    const val MAX_AMOUNT = 10_000_000_000_000L

    /** Giữ chữ số, bỏ số 0 đầu, cắt còn [MAX_DIGITS] chữ số. "1.500.000 đ" -> "1500000"; "abc" -> "". */
    fun sanitize(raw: String): String {
        val digits = raw.filter { it in '0'..'9' }.trimStart('0')
        return digits.take(MAX_DIGITS)
    }

    /** Số tiền hợp lệ (1..MAX_AMOUNT) hoặc null khi rỗng, bằng 0 hoặc vượt trần. */
    fun parseValid(input: String): Long? {
        val value = input.toLongOrNull() ?: return null
        return value.takeIf { it in MIN_AMOUNT..MAX_AMOUNT }
    }

    /** Có nhập nhưng vượt trần 10.000.000.000.000 (14 chữ số vẫn có thể vượt). */
    fun isOverMax(input: String): Boolean = (input.toLongOrNull() ?: 0L) > MAX_AMOUNT

    /**
     * Chip cộng nhanh: cộng dồn [delta] vào số đang nhập (rỗng = 0). null nếu vượt trần [MAX_AMOUNT]
     * (chip khi đó bị vô hiệu); kết quả đã qua [sanitize].
     */
    fun quickAdd(current: String, delta: Long): String? {
        val sum = (current.toLongOrNull() ?: 0L) + delta
        return if (sum in MIN_AMOUNT..MAX_AMOUNT) sanitize(sum.toString()) else null
    }

    /** Định dạng 1.500.000 đ, chỉ dùng cho hiển thị tiền VNĐ nguyên. */
    fun format(amount: Long): String {
        val negative = amount < 0
        val digits = Math.abs(amount).toString()
        val out = StringBuilder()
        digits.forEachIndexed { index, c ->
            if (index > 0 && (digits.length - index) % 3 == 0) out.append('.')
            out.append(c)
        }
        return (if (negative) "-" else "") + out + " đ"
    }
}

/** Lọc ký tự cho các ô chữ của thu chi (người nhận, tên danh mục, ghi chú, lý do hủy). */
object TextInput {
    private val allowedPunctuation = setOf('.', ',', '-', '\'', '&', '/', '(', ')', '+')

    private fun isAllowedChar(c: Char): Boolean =
        c.isLetterOrDigit() || c == ' ' || c in allowedPunctuation ||
            Character.getType(c) == Character.NON_SPACING_MARK.toInt() ||
            Character.getType(c) == Character.COMBINING_SPACING_MARK.toInt()

    /** Tên một dòng: giữ chữ (có dấu), số, khoảng trắng và `. , - ' & / ( ) +`; cắt còn [maxLength]. Không cắt khoảng trắng khi đang gõ. */
    fun sanitizeSingleLine(raw: String, maxLength: Int): String =
        raw.filter { isAllowedChar(it) }.take(maxLength)

    /** Khi gửi: cắt hai đầu và gộp khoảng trắng liền nhau; rỗng thì null. */
    fun normalizeForSubmit(value: String): String? =
        value.trim().replace(Regex("\\s+"), " ").ifEmpty { null }

    /** Nhiều dòng (ghi chú, lý do): bỏ ký tự điều khiển trừ xuống dòng, cắt còn [maxLength]. */
    fun sanitizeMultiLine(raw: String, maxLength: Int): String =
        raw.filter { it == '\n' || !Character.isISOControl(it) }.take(maxLength)

    /** Nhiều dòng khi gửi: cắt hai đầu; rỗng hoặc chỉ khoảng trắng thì null. */
    fun trimmedOrNull(value: String): String? = value.trim().ifEmpty { null }
}

package com.pos.tax.reconciliation.core.validation

/** Quy tắc nhập liệu dùng chung, thuần Kotlin để kiểm thử (M1-R2, BR-SEC-03). */
object Validators {
    const val PASSWORD_MIN_LENGTH = 8

    private val EMAIL = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")
    private val PHONE = Regex("^(\\+84|0)\\d{9}$")

    fun isValidEmail(value: String): Boolean = EMAIL.matches(value.trim())

    /** Số điện thoại Việt Nam: 0xxxxxxxxx hoặc +84xxxxxxxxx. */
    fun isValidPhone(value: String): Boolean = PHONE.matches(value.trim().replace(" ", ""))

    /** Tối thiểu 8 ký tự, có chữ hoa, chữ thường và chữ số. */
    fun isStrongPassword(value: String): Boolean =
        value.length >= PASSWORD_MIN_LENGTH &&
            value.any { it.isUpperCase() } &&
            value.any { it.isLowerCase() } &&
            value.any { it.isDigit() }

    /** Gợi ý tên đăng nhập từ email: phần trước dấu @. */
    fun usernameFromEmail(email: String): String =
        email.trim().substringBefore('@').take(100)

    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val DIGITS = "23456789"

    /** Mật khẩu tạm thời đạt quy tắc mạnh, bỏ ký tự dễ nhầm (0/O, 1/l/I). */
    fun generatePassword(random: java.util.Random = java.security.SecureRandom(), length: Int = 10): String {
        val size = length.coerceAtLeast(PASSWORD_MIN_LENGTH)
        val chars = mutableListOf(
            UPPER[random.nextInt(UPPER.length)],
            LOWER[random.nextInt(LOWER.length)],
            DIGITS[random.nextInt(DIGITS.length)]
        )
        val all = UPPER + LOWER + DIGITS
        while (chars.size < size) chars += all[random.nextInt(all.length)]
        chars.shuffle(random)
        return chars.joinToString("")
    }
}

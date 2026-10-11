package com.pos.tax.reconciliation.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Băm PIN 4 số bằng PBKDF2-HMAC-SHA256 kèm muối ngẫu nhiên; chuỗi lưu có dạng "muối:băm" (hex; tránh java.util.Base64 vì minSdk 24). */
object PinHasher {
    private const val ITERATIONS = 20_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private val random = SecureRandom()

    fun isValidPin(pin: String): Boolean = pin.length == 4 && pin.all { it in '0'..'9' }

    fun hash(pin: String, salt: ByteArray = ByteArray(SALT_BYTES).also { random.nextBytes(it) }): String {
        return toHex(salt) + ":" + toHex(derive(pin, salt))
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = fromHex(parts[0]) ?: return false
        val expected = fromHex(parts[1]) ?: return false
        return MessageDigest.isEqual(derive(pin, salt), expected)
    }

    private fun toHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun fromHex(s: String): ByteArray? {
        if (s.isEmpty() || s.length % 2 != 0) return null
        val out = ByteArray(s.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(s[2 * i], 16)
            val lo = Character.digit(s[2 * i + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        // PBKDF2WithHmacSHA256 chỉ có từ API 26; máy API 24-25 dùng SHA1 (cùng máy luôn cùng thuật toán).
        val factory = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        } catch (e: java.security.NoSuchAlgorithmException) {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        }
        return factory.generateSecret(spec).encoded
    }
}

/** Khi nào cần khóa lại: ở nền từ [timeoutMs] trở lên (mặc định 5 phút, BR-SEC-07). */
object LockPolicy {
    const val DEFAULT_TIMEOUT_MS = 5 * 60 * 1000L

    fun shouldLock(pinSet: Boolean, backgroundedAt: Long?, now: Long, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Boolean {
        if (!pinSet || backgroundedAt == null) return false
        val away = now - backgroundedAt
        // Đồng hồ bị chỉnh lùi (away < 0) cũng coi như hết hạn để không mở khóa nhầm.
        return away < 0 || away >= timeoutMs
    }
}

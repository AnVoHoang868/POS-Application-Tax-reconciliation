package com.pos.tax.reconciliation.core.util

import java.security.SecureRandom
import java.util.UUID

/** UUIDv7 (RFC 9562): 48-bit unix ms timestamp + random. Dùng làm id idempotency do client sinh. */
object UuidV7 {
    private val random = SecureRandom()

    fun generate(nowMillis: Long = System.currentTimeMillis()): String {
        val bytes = ByteArray(16).also { random.nextBytes(it) }
        for (i in 0..5) bytes[i] = (nowMillis shr (8 * (5 - i))).toByte()
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x70).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        var msb = 0L
        var lsb = 0L
        for (i in 0..7) msb = (msb shl 8) or (bytes[i].toLong() and 0xFF)
        for (i in 8..15) lsb = (lsb shl 8) or (bytes[i].toLong() and 0xFF)
        return UUID(msb, lsb).toString()
    }
}

package com.pos.tax.reconciliation.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.UUID

class UuidV7Test {
    @Test
    fun generatesVersion7AndRfc4122Variant() {
        val id = UUID.fromString(UuidV7.generate())
        assertEquals(7, id.version())
        assertEquals(2, id.variant())
    }

    @Test
    fun embedsTimestampInHighBitsAndIsUnique() {
        val t = 1_790_000_000_000L
        val id = UUID.fromString(UuidV7.generate(t))
        assertEquals(t, id.mostSignificantBits ushr 16)
        assertNotEquals(UuidV7.generate(t), UuidV7.generate(t))
    }

    @Test
    fun laterTimestampSortsAfterEarlier() {
        val a = UuidV7.generate(1_000L)
        val b = UuidV7.generate(2_000L)
        assert(a < b)
    }
}

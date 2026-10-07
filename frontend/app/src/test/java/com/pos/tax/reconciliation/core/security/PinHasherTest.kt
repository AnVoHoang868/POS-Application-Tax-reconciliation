package com.pos.tax.reconciliation.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    @Test
    fun acceptsOnlyFourDigits() {
        assertTrue(PinHasher.isValidPin("0123"))
        assertFalse(PinHasher.isValidPin("123"))
        assertFalse(PinHasher.isValidPin("12345"))
        assertFalse(PinHasher.isValidPin("12a4"))
        assertFalse(PinHasher.isValidPin(""))
    }

    @Test
    fun verifiesCorrectPinAndRejectsWrongOne() {
        val stored = PinHasher.hash("2468")
        assertTrue(PinHasher.verify("2468", stored))
        assertFalse(PinHasher.verify("2469", stored))
    }

    @Test
    fun saltMakesHashesDifferent() {
        assertNotEquals(PinHasher.hash("1111"), PinHasher.hash("1111"))
    }

    @Test
    fun storedValueDoesNotContainThePin() {
        assertFalse(PinHasher.hash("7391").contains("7391"))
    }

    @Test
    fun malformedStoredValueNeverVerifies() {
        assertFalse(PinHasher.verify("1234", "not-a-hash"))
        assertFalse(PinHasher.verify("1234", "###:###"))
    }
}

class LockPolicyTest {
    private val five = LockPolicy.DEFAULT_TIMEOUT_MS

    @Test
    fun locksAfterFiveMinutesInBackground() {
        assertTrue(LockPolicy.shouldLock(true, backgroundedAt = 0, now = five))
        assertTrue(LockPolicy.shouldLock(true, backgroundedAt = 0, now = five + 1))
    }

    @Test
    fun doesNotLockBeforeTimeout() {
        assertFalse(LockPolicy.shouldLock(true, backgroundedAt = 0, now = five - 1))
    }

    @Test
    fun neverLocksWithoutPinOrBackgroundTimestamp() {
        assertFalse(LockPolicy.shouldLock(false, 0, five * 10))
        assertFalse(LockPolicy.shouldLock(true, null, five * 10))
    }

    @Test
    fun clockMovedBackwardsLocks() {
        assertTrue(LockPolicy.shouldLock(true, backgroundedAt = 10_000, now = 5_000))
    }

    @Test
    fun defaultTimeoutIsFiveMinutes() {
        assertEquals(300_000L, five)
    }
}

package com.pos.tax.reconciliation.ui.feature.ai_chat

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RobotMoodLogicTest {

    @Test
    fun `blink delay stays within 3 to 5 seconds and is never negative`() {
        val random = Random(42)
        repeat(1_000) {
            val d = nextBlinkDelayMs(random)
            assertTrue(d >= 0)
            assertTrue(d in BLINK_MIN_MS..BLINK_MAX_MS)
        }
    }

    @Test
    fun `answering maps to THINKING even with a trailing error or happy flag`() {
        val state = AiChatUiState(isAnswering = true, items = listOf(ChatItem.Error(1, AiErrorKind.Busy, "q")))
        assertEquals(RobotMood.THINKING, robotMoodFor(state, happyActive = true))
    }

    @Test
    fun `fresh answer is HAPPY then IDLE once the hold is over`() {
        val state = AiChatUiState(items = listOf(ChatItem.User(0, "q"), ChatItem.Assistant(1, "a", emptyList())))
        assertEquals(RobotMood.HAPPY, robotMoodFor(state, happyActive = true))
        assertEquals(RobotMood.IDLE, robotMoodFor(state, happyActive = false))
    }

    @Test
    fun `trailing error maps to ERROR`() {
        val state = AiChatUiState(items = listOf(ChatItem.User(0, "q"), ChatItem.Error(1, AiErrorKind.Busy, "q")))
        assertEquals(RobotMood.ERROR, robotMoodFor(state, happyActive = false))
    }

    @Test
    fun `empty chat is IDLE and happy flag without an answer is ignored`() {
        assertEquals(RobotMood.IDLE, robotMoodFor(AiChatUiState(), happyActive = false))
        assertEquals(RobotMood.IDLE, robotMoodFor(AiChatUiState(), happyActive = true))
    }
}

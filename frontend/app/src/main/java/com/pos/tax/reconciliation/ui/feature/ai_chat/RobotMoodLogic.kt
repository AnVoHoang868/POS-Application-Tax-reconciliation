package com.pos.tax.reconciliation.ui.feature.ai_chat

import kotlin.random.Random

/** Facial state of the robot mascot. */
enum class RobotMood { IDLE, THINKING, HAPPY, ERROR }

/** Blink gap bounds (ms) of the idle robot. */
const val BLINK_MIN_MS = 3_000L
const val BLINK_MAX_MS = 5_000L

/** How long the HAPPY face stays after an answer arrives (ms). */
const val HAPPY_HOLD_MS = 1_800L

/** Random pause before the next blink, always within [BLINK_MIN_MS]..[BLINK_MAX_MS]. */
fun nextBlinkDelayMs(random: Random = Random.Default): Long = random.nextLong(BLINK_MIN_MS, BLINK_MAX_MS + 1)

/**
 * Maps the chat state to a mood. Sending wins, then a trailing error, then a fresh answer
 * ([happyActive] is true only for [HAPPY_HOLD_MS] after the answer arrived); otherwise idle.
 */
fun robotMoodFor(state: AiChatUiState, happyActive: Boolean): RobotMood = when {
    state.isAnswering -> RobotMood.THINKING
    state.items.lastOrNull() is ChatItem.Error -> RobotMood.ERROR
    happyActive && state.items.lastOrNull() is ChatItem.Assistant -> RobotMood.HAPPY
    else -> RobotMood.IDLE
}

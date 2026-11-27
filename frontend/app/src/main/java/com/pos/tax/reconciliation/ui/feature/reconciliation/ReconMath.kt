package com.pos.tax.reconciliation.ui.feature.reconciliation

import com.pos.tax.reconciliation.ui.common.ChipTone

/** Smallest share a non-zero segment gets, so a rare result stays visible on the status bar. */
const val RECON_MIN_SEGMENT_FRACTION = 0.04f

/**
 * Share of each segment of the status bar, in the order of [counts]. All zero (or negative) gives all zeros (the screen
 * then draws a neutral bar). A non-zero count never gets less than [RECON_MIN_SEGMENT_FRACTION]; the result sums to 1.
 */
fun statusSegmentFractions(counts: List<Int>): List<Float> {
    val safe = counts.map { it.coerceAtLeast(0) }
    val total = safe.sum()
    if (total == 0) return safe.map { 0f }
    val boosted = safe.map { if (it == 0) 0f else maxOf(it.toFloat() / total, RECON_MIN_SEGMENT_FRACTION) }
    val sum = boosted.sum()
    return boosted.map { it / sum }
}

/** Waiting longer than a day warns (yellow), longer than three days is urgent (red); shorter is neutral. */
fun unverifiedWaitTone(hoursWaiting: Int): ChipTone = when {
    hoursWaiting >= 72 -> ChipTone.Error
    hoursWaiting >= 24 -> ChipTone.Warning
    else -> ChipTone.Neutral
}

package com.pos.tax.reconciliation.ui.feature.reports

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The period of a report screen: chips, the date range dialog, the 366-day limit and the saved state. */
class ReportPeriodTest {

    private val start = PeriodState(TEST_TODAY, TEST_THIS_MONTH)

    @Test
    fun `a chip sets the range of that chip and closes the dialog`() {
        val s = start.copy(showPicker = true, refused = true).reduce(PeriodEvent.OnQuick(QuickRange.LastMonth))
        assertEquals(TEST_LAST_MONTH, s.range)
        assertEquals(QuickRange.LastMonth, s.quick)
        assertFalse(s.showPicker)
        assertFalse(s.refused)
    }

    @Test
    fun `the dialog opens and closes without touching the range`() {
        assertTrue(start.reduce(PeriodEvent.OnOpenPicker).showPicker)
        assertFalse(start.reduce(PeriodEvent.OnOpenPicker).reduce(PeriodEvent.OnClosePicker).showPicker)
        assertEquals(TEST_THIS_MONTH, start.reduce(PeriodEvent.OnOpenPicker).range)
    }

    @Test
    fun `a custom range matches no chip`() {
        val s = start.reduce(PeriodEvent.OnCustom(VnDate(2026, 8, 1), TEST_TODAY))
        assertEquals(ReportRange(VnDate(2026, 8, 1), TEST_TODAY), s.range)
        assertNull(s.quick)
    }

    @Test
    fun `366 days are accepted and 367 are refused with the old range kept`() {
        val ok = start.reduce(PeriodEvent.OnCustom(TEST_TODAY.plusDays(-365), TEST_TODAY))
        assertEquals(366L, ok.range.days)
        assertFalse(ok.refused)

        val refused = start.copy(showPicker = true).reduce(PeriodEvent.OnCustom(TEST_TODAY.plusDays(-366), TEST_TODAY))
        assertTrue(refused.refused)
        assertFalse(refused.showPicker)
        assertEquals(TEST_THIS_MONTH, refused.range)
    }

    @Test
    fun `an end before the start is refused`() {
        val s = start.reduce(PeriodEvent.OnCustom(TEST_TODAY, VnDate(2026, 11, 1)))
        assertTrue(s.refused)
        assertEquals(TEST_THIS_MONTH, s.range)
    }

    @Test
    fun `the saved state gives the range back, and anything unusable gives this month`() {
        val saved = SavedStateHandle().apply { savePeriod(TEST_LAST_MONTH) }
        assertEquals(TEST_LAST_MONTH, saved.initialPeriod(TEST_TODAY).range)
        assertEquals(TEST_THIS_MONTH, SavedStateHandle().initialPeriod(TEST_TODAY).range)
        assertEquals(TEST_THIS_MONTH, SavedStateHandle(mapOf(ARG_FROM to "not a date", ARG_TO to "2026-11-26")).initialPeriod(TEST_TODAY).range)
        assertEquals(TEST_THIS_MONTH, SavedStateHandle(mapOf(ARG_FROM to "2020-01-01", ARG_TO to "2026-11-26")).initialPeriod(TEST_TODAY).range)
        assertEquals(TEST_THIS_MONTH, SavedStateHandle(mapOf(ARG_FROM to "2026-11-20", ARG_TO to "2026-11-01")).initialPeriod(TEST_TODAY).range)
    }
}

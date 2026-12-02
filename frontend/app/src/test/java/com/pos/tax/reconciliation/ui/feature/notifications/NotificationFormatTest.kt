package com.pos.tax.reconciliation.ui.feature.notifications

import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import com.pos.tax.reconciliation.domain.model.notification.NotificationEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nhóm theo ngày giờ Việt Nam và nhãn thời gian tương đối. */
class NotificationFormatTest {
    // 2026-12-02 17:00 giờ Việt Nam
    private val now = IsoDate.toMillis("2026-12-02T10:00:00Z")!!

    private fun note(id: String, createdAt: String) = AppNotification(
        id = id, event = NotificationEvent.RETURN_PENDING, entityType = "return", entityId = id,
        title = "t", body = "b", createdAt = createdAt, isRead = false
    )

    @Test
    fun `days are cut at midnight in Vietnam time, not UTC`() {
        // 20:00 UTC on 1 December is 03:00 on 2 December in Vietnam: still today
        assertEquals(DayGroup.Today, dayGroupOf("2026-12-01T20:00:00Z", now))
        // 16:59 UTC on 1 December is 23:59 on 1 December in Vietnam: yesterday
        assertEquals(DayGroup.Yesterday, dayGroupOf("2026-12-01T16:59:00Z", now))
        assertEquals(DayGroup.Earlier, dayGroupOf("2026-11-29T05:00:00Z", now))
    }

    @Test
    fun `an unreadable time falls into earlier`() {
        assertEquals(DayGroup.Earlier, dayGroupOf("not a date", now))
    }

    @Test
    fun `a header is inserted once per day group and the order is kept`() {
        val rows = groupByDay(
            listOf(
                note("a", "2026-12-02T09:00:00Z"), note("b", "2026-12-02T01:00:00Z"),
                note("c", "2026-12-01T10:00:00Z"), note("d", "2026-11-20T10:00:00Z")
            ),
            now
        )
        val shape = rows.map { if (it is NotificationRow.Header) "H:${it.group}" else (it as NotificationRow.Item).notification.id }
        assertEquals(listOf("H:Today", "a", "b", "H:Yesterday", "c", "H:Earlier", "d"), shape)
    }

    @Test
    fun `an empty list has no rows`() {
        assertTrue(groupByDay(emptyList(), now).isEmpty())
    }

    @Test
    fun `relative time steps from just now to minutes to hours to a date`() {
        assertEquals(RelativeTime.JustNow, relativeTime("2026-12-02T09:59:30Z", now))
        assertEquals(RelativeTime.Minutes(5), relativeTime("2026-12-02T09:55:00Z", now))
        assertEquals(RelativeTime.Hours(3), relativeTime("2026-12-02T07:00:00Z", now))
        assertTrue(relativeTime("2026-11-30T10:00:00Z", now) is RelativeTime.Absolute)
    }

    @Test
    fun `a time in the future counts as just now`() {
        assertEquals(RelativeTime.JustNow, relativeTime("2026-12-02T10:05:00Z", now))
    }
}

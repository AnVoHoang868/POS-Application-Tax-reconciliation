package com.pos.tax.reconciliation.core.push

import com.pos.tax.reconciliation.domain.model.notification.NotificationEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkTest {
    @Test
    fun `extras of an app notification become a link`() {
        val link = DeepLink.fromExtras(
            mapOf("event" to "RETURN_PENDING", "entity_id" to "r1", "notification_id" to "n1", "google.sent_time" to "1")
        )
        assertEquals(DeepLink(NotificationEvent.RETURN_PENDING, "r1", "n1"), link)
    }

    @Test
    fun `an intent without an event is not a notification tap`() {
        assertNull(DeepLink.fromExtras(emptyMap()))
        assertNull(DeepLink.fromExtras(mapOf("entity_id" to "r1")))
    }

    @Test
    fun `blank ids are dropped and an unknown event is kept as unknown`() {
        val link = DeepLink.fromExtras(mapOf("event" to "FROM_THE_FUTURE", "entity_id" to " ", "notification_id" to ""))
        assertEquals(DeepLink(NotificationEvent.UNKNOWN, null, null), link)
    }

    @Test
    fun `the store hands a link out exactly once`() {
        val store = PendingDeepLinkStore()
        assertNull(store.consume())
        val link = DeepLink(NotificationEvent.STOCK_COUNT_PENDING, "a1", "n1")
        store.post(link)
        assertEquals(link, store.pending.value)
        assertEquals(link, store.consume())
        assertNull(store.consume())
        assertNull(store.pending.value)
    }

    @Test
    fun `a newer tap replaces an unconsumed one`() {
        val store = PendingDeepLinkStore()
        store.post(DeepLink(NotificationEvent.RETURN_PENDING, "old", null))
        val newer = DeepLink(NotificationEvent.RETURN_APPROVED, "new", null)
        store.post(newer)
        assertEquals(newer, store.consume())
    }
}

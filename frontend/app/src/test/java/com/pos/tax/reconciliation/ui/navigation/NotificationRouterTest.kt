package com.pos.tax.reconciliation.ui.navigation

import android.net.Uri
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.notification.NotificationEvent
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.net.URLEncoder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Đích của từng loại thông báo, kiểm quyền và các trường hợp không có đích. */
class NotificationRouterTest {

    // android.net.Uri is not available in plain unit tests: stand in with the same percent-encoding.
    @Before
    fun encodeLikeAndroid() {
        mockkStatic(Uri::class)
        every { Uri.encode(any()) } answers { URLEncoder.encode(firstArg<String>(), "UTF-8").replace("+", "%20") }
    }

    @After
    fun restoreUri() = unmockkStatic(Uri::class)

    private fun target(event: NotificationEvent, id: String?, vararg flags: String) =
        NotificationRouter.targetFor(event, id) { it in flags }

    @Test
    fun `a pending return opens the return for an approver`() {
        assertEquals(
            NotificationTarget.Open("returns/detail/r1"),
            target(NotificationEvent.RETURN_PENDING, "r1", Permissions.RETURN_APPROVE)
        )
    }

    @Test
    fun `a pending return needs the approve flag, create alone is not enough`() {
        assertEquals(
            NotificationTarget.NoPermission,
            target(NotificationEvent.RETURN_PENDING, "r1", Permissions.RETURN_CREATE)
        )
    }

    @Test
    fun `return results open the return for the author`() {
        listOf(NotificationEvent.RETURN_APPROVED, NotificationEvent.RETURN_REJECTED).forEach { event ->
            assertEquals(NotificationTarget.Open("returns/detail/r2"), target(event, "r2", Permissions.RETURN_CREATE))
        }
    }

    @Test
    fun `stock count events open the stock count for either stock flag`() {
        NotificationEvent.entries.filter { it.name.startsWith("STOCK_COUNT") }.forEach { event ->
            assertEquals(NotificationTarget.Open("stock_counts/a1"), target(event, "a1", Permissions.STOCK_COUNT))
            assertEquals(NotificationTarget.Open("stock_counts/a1"), target(event, "a1", Permissions.STOCK_ADJUST_APPROVE))
            assertEquals(NotificationTarget.NoPermission, target(event, "a1", Permissions.SALE_CREATE))
        }
    }

    @Test
    fun `a bank review opens the reconciliation page without needing an entity id`() {
        assertEquals(
            NotificationTarget.Open(ScreenDestination.ReconciliationPage.route),
            target(NotificationEvent.BANK_TRANSFER_REVIEW, null, Permissions.RECONCILIATION_MANAGE)
        )
        assertEquals(
            NotificationTarget.NoPermission,
            target(NotificationEvent.BANK_TRANSFER_REVIEW, "batch", Permissions.SALE_CREATE)
        )
    }

    @Test
    fun `a notification without an entity id has no destination`() {
        assertEquals(NotificationTarget.None, target(NotificationEvent.RETURN_PENDING, null, Permissions.RETURN_APPROVE))
        assertEquals(NotificationTarget.None, target(NotificationEvent.STOCK_COUNT_PENDING, null, Permissions.STOCK_COUNT))
    }

    @Test
    fun `an unknown event stays on the list`() {
        assertEquals(NotificationTarget.None, target(NotificationEvent.UNKNOWN, "x", Permissions.RETURN_APPROVE))
        assertEquals(NotificationEvent.UNKNOWN, NotificationEvent.fromCode("SOMETHING_NEW"))
        assertEquals(NotificationEvent.UNKNOWN, NotificationEvent.fromCode(null))
    }

    @Test
    fun `a tax alert opens the tax screen for anyone who can view or manage tax`() {
        val taxEvents = listOf(
            NotificationEvent.TAX_NEAR_EXEMPT, NotificationEvent.TAX_EXEMPT_EXCEEDED,
            NotificationEvent.TAX_EINVOICE_DUE_SOON, NotificationEvent.TAX_EINVOICE_OVERDUE,
            NotificationEvent.TAX_REVENUE_BACK_UNDER
        )
        taxEvents.forEach { event ->
            assertEquals(NotificationTarget.Open("tax"), target(event, null, Permissions.TAX_MANAGE))
            assertEquals(NotificationTarget.Open("tax"), target(event, null, Permissions.TAX_VIEW))
            assertEquals(NotificationTarget.NoPermission, target(event, null, Permissions.RETURN_APPROVE))
        }
    }

    @Test
    fun `the tax event codes match what the server sends`() {
        assertEquals(NotificationEvent.TAX_NEAR_EXEMPT, NotificationEvent.fromCode("TAX_NEAR_EXEMPT"))
        assertEquals(NotificationEvent.TAX_REVENUE_BACK_UNDER, NotificationEvent.fromCode("TAX_REVENUE_BACK_UNDER"))
    }
}

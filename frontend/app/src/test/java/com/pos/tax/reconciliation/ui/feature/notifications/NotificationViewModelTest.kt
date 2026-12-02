package com.pos.tax.reconciliation.ui.feature.notifications

import android.net.Uri
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import com.pos.tax.reconciliation.domain.model.notification.NotificationEvent
import com.pos.tax.reconciliation.domain.usecase.notification.GetNotificationsUseCase
import com.pos.tax.reconciliation.domain.usecase.notification.MarkAllNotificationsReadUseCase
import com.pos.tax.reconciliation.domain.usecase.notification.MarkNotificationReadUseCase
import com.pos.tax.reconciliation.domain.usecase.notification.RefreshUnreadUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Hộp thoại xác nhận "đánh dấu tất cả đã đọc" và luồng bấm một thông báo. */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationViewModelTest {

    private val permissions = mockk<PermissionChecker>()
    private val getNotifications = mockk<GetNotificationsUseCase>()
    private val markRead = mockk<MarkNotificationReadUseCase>()
    private val markAllRead = mockk<MarkAllNotificationsReadUseCase>()
    private val refreshUnread = mockk<RefreshUnreadUseCase>()
    private lateinit var vm: NotificationViewModel

    private fun note(id: String, event: NotificationEvent = NotificationEvent.RETURN_PENDING, read: Boolean = false) =
        AppNotification(
            id = id, event = event, entityType = "return", entityId = "r$id", title = "t", body = "b",
            createdAt = "2026-12-02T09:00:00Z", isRead = read
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // android.net.Uri is not available in plain unit tests (the route builders percent-encode ids).
        mockkStatic(Uri::class)
        every { Uri.encode(any()) } answers { URLEncoder.encode(firstArg<String>(), "UTF-8").replace("+", "%20") }
        every { permissions.has(any()) } returns false
        every { permissions.has(Permissions.RETURN_APPROVE) } returns true
        coEvery { getNotifications(any(), any()) } returns
            AppResult.Success(PagedResult(listOf(note("1"), note("2")), null, 2L))
        coEvery { refreshUnread() } returns Unit
        coEvery { markRead(any()) } returns AppResult.Success(Unit)
        coEvery { markAllRead() } returns AppResult.Success(Unit)
        vm = NotificationViewModel(permissions, getNotifications, markRead, markAllRead, refreshUnread)
        vm.onEvent(NotificationUiEvent.OnScreenResumed)
    }

    @After
    fun tearDown() {
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    @Test
    fun `the list loads and shows unread items`() {
        val state = vm.uiState.value
        assertEquals(2, state.items.size)
        assertTrue(state.hasUnread)
        assertFalse(state.showMarkAllConfirm)
    }

    @Test
    fun `tapping mark all only asks for confirmation and changes nothing`() {
        vm.onEvent(NotificationUiEvent.OnMarkAllClicked)

        assertTrue(vm.uiState.value.showMarkAllConfirm)
        assertTrue(vm.uiState.value.items.all { !it.isRead })
        coVerify(exactly = 0) { markAllRead() }
    }

    @Test
    fun `cancelling the confirmation keeps everything unread`() {
        vm.onEvent(NotificationUiEvent.OnMarkAllClicked)
        vm.onEvent(NotificationUiEvent.OnMarkAllDismissed)

        assertFalse(vm.uiState.value.showMarkAllConfirm)
        assertTrue(vm.uiState.value.items.all { !it.isRead })
        coVerify(exactly = 0) { markAllRead() }
    }

    @Test
    fun `confirming marks every item read once and tells the user`() = runTest {
        vm.uiEffect.test {
            vm.onEvent(NotificationUiEvent.OnMarkAllClicked)
            vm.onEvent(NotificationUiEvent.OnMarkAllConfirmed)

            assertEquals(NotificationUiEffect.ShowMessage(R.string.noti_all_read_done), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        assertFalse(vm.uiState.value.showMarkAllConfirm)
        assertTrue(vm.uiState.value.items.all { it.isRead })
        assertFalse(vm.uiState.value.hasUnread)
        coVerify(exactly = 1) { markAllRead() }
    }

    @Test
    fun `a failed mark all restores the real state from the server`() = runTest {
        coEvery { markAllRead() } returns AppResult.Failure(com.pos.tax.reconciliation.core.result.AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(NotificationUiEvent.OnMarkAllClicked)
            vm.onEvent(NotificationUiEvent.OnMarkAllConfirmed)

            assertEquals(NotificationUiEffect.ShowMessage(R.string.noti_mark_failed), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        // the list was reloaded from the server, where the items are still unread
        assertTrue(vm.uiState.value.items.all { !it.isRead })
    }

    @Test
    fun `tapping an unread item marks it read and opens its screen for an approver`() = runTest {
        vm.uiEffect.test {
            vm.onEvent(NotificationUiEvent.OnItemClicked(note("1")))

            assertEquals(NotificationUiEffect.Navigate("returns/detail/r1"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(vm.uiState.value.items.first { it.id == "1" }.isRead)
        assertFalse(vm.uiState.value.items.first { it.id == "2" }.isRead)
        coVerify(exactly = 1) { markRead("1") }
    }

    @Test
    fun `tapping an item the user can no longer open shows a message instead of a blank screen`() = runTest {
        every { permissions.has(Permissions.RETURN_APPROVE) } returns false
        vm.uiEffect.test {
            vm.onEvent(NotificationUiEvent.OnItemClicked(note("1")))

            assertEquals(NotificationUiEffect.ShowMessage(R.string.noti_no_permission), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }
}

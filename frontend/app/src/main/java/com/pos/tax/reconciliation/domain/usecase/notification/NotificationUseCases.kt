package com.pos.tax.reconciliation.domain.usecase.notification

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import com.pos.tax.reconciliation.domain.repository.NotificationRepository
import javax.inject.Inject

class GetNotificationsUseCase @Inject constructor(private val repository: NotificationRepository) {
    suspend operator fun invoke(unreadOnly: Boolean, cursor: String?): AppResult<PagedResult<AppNotification>> =
        repository.list(unreadOnly, cursor)
}

class MarkNotificationReadUseCase @Inject constructor(private val repository: NotificationRepository) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.markRead(id)
}

class MarkAllNotificationsReadUseCase @Inject constructor(private val repository: NotificationRepository) {
    suspend operator fun invoke(): AppResult<Unit> = repository.markAllRead()
}

class RefreshUnreadUseCase @Inject constructor(private val repository: NotificationRepository) {
    suspend operator fun invoke() = repository.refreshUnread()
}

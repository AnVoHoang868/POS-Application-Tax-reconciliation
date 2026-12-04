package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.NotificationApiService
import com.pos.tax.reconciliation.data.remote.dto.notification.MarkReadRequestDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import com.pos.tax.reconciliation.domain.repository.NotificationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val api: NotificationApiService
) : NotificationRepository {

    private val _unread = MutableStateFlow(0)
    override val unreadCount: StateFlow<Int> = _unread.asStateFlow()

    override suspend fun list(unreadOnly: Boolean, cursor: String?): AppResult<PagedResult<AppNotification>> =
        safeApiCall { api.list(unreadOnly = unreadOnly, cursor = cursor) }
            .map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun refreshUnread() {
        val result = safeApiCall { api.unreadCount() }
        if (result is AppResult.Success) _unread.value = result.data.unread
    }

    override suspend fun markRead(id: String): AppResult<Unit> {
        val result = safeApiCall { api.markRead(MarkReadRequestDto(ids = listOf(id))) }
        return when (result) {
            is AppResult.Success -> {
                if (result.data.updated > 0) _unread.update { (it - result.data.updated).coerceAtLeast(0) }
                AppResult.Success(Unit)
            }
            else -> result.map { }
        }
    }

    override suspend fun markAllRead(): AppResult<Unit> {
        val result = safeApiCall { api.markRead(MarkReadRequestDto(all = true)) }
        if (result is AppResult.Success) _unread.value = 0
        return result.map { }
    }

    override fun clear() {
        _unread.value = 0
    }
}

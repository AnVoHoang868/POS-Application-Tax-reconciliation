package com.pos.tax.reconciliation.data.remote.dto.notification

import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import com.pos.tax.reconciliation.domain.model.notification.NotificationEvent
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Một thông báo của người dùng hiện tại (GET /notifications). */
@JsonClass(generateAdapter = true)
data class NotificationDto(
    @Json(name = "id") val id: String,
    @Json(name = "event_type") val eventType: String,
    @Json(name = "entity_type") val entityType: String? = null,
    @Json(name = "entity_id") val entityId: String? = null,
    @Json(name = "title") val title: String = "",
    @Json(name = "body") val body: String = "",
    @Json(name = "created_at") val createdAt: String = "",
    @Json(name = "read_at") val readAt: String? = null
) {
    fun toDomain() = AppNotification(
        id = id, event = NotificationEvent.fromCode(eventType), entityType = entityType, entityId = entityId,
        title = title, body = body, createdAt = createdAt, isRead = readAt != null
    )
}

@JsonClass(generateAdapter = true)
data class UnreadCountDto(@Json(name = "unread") val unread: Int = 0)

/** POST /notifications/read: danh sách `ids` hoặc `all = true`. */
@JsonClass(generateAdapter = true)
data class MarkReadRequestDto(
    @Json(name = "ids") val ids: List<String>? = null,
    @Json(name = "all") val all: Boolean = false
)

@JsonClass(generateAdapter = true)
data class MarkReadResultDto(@Json(name = "updated") val updated: Int = 0)

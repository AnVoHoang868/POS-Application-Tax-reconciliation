package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.notification.MarkReadRequestDto
import com.pos.tax.reconciliation.data.remote.dto.notification.MarkReadResultDto
import com.pos.tax.reconciliation.data.remote.dto.notification.NotificationDto
import com.pos.tax.reconciliation.data.remote.dto.notification.UnreadCountDto
import com.pos.tax.reconciliation.data.remote.dto.push.PushTokenDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface NotificationApiService {
    /** Gắn token FCM với người đang đăng nhập (204). Gọi lại với cùng token thì chỉ làm mới. */
    @POST("devices/push-token")
    suspend fun registerToken(@Body body: PushTokenDto): Response<Unit>

    /** Hủy gắn token (khi đăng xuất), 204. */
    @POST("devices/push-token/remove")
    suspend fun removeToken(@Body body: PushTokenDto): Response<Unit>

    /** Thông báo của tôi, mới nhất trước. */
    @GET("notifications")
    suspend fun list(
        @Query("unread_only") unreadOnly: Boolean = false,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<NotificationDto>>>

    @GET("notifications/unread-count")
    suspend fun unreadCount(): Response<ApiEnvelope<UnreadCountDto>>

    @POST("notifications/read")
    suspend fun markRead(@Body body: MarkReadRequestDto): Response<ApiEnvelope<MarkReadResultDto>>
}

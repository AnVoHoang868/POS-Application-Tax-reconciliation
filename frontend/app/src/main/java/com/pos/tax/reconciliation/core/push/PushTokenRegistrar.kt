package com.pos.tax.reconciliation.core.push

import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import com.pos.tax.reconciliation.BuildConfig
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.remote.api.NotificationApiService
import com.pos.tax.reconciliation.data.remote.dto.push.PushTokenDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Giữ token FCM của máy này gắn với người đang đăng nhập: đăng ký mỗi khi có phiên mới, khi FCM cấp token mới, và hủy
 * khi đăng xuất. Mọi lỗi (không có Google Play Services, mất mạng) chỉ bị bỏ qua: thông báo vẫn xem được trong ứng
 * dụng. Không ghi token ra log.
 */
@Singleton
class PushTokenRegistrar @Inject constructor(
    private val tokenManager: TokenManager,
    private val api: NotificationApiService
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    /** Gọi một lần khi ứng dụng khởi động. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            tokenManager.sessionFlow.collect { (token, userId) ->
                if (token != null && userId != null) register(fetchFcmToken())
            }
        }
    }

    /** FCM cấp token mới (cài lại, xóa dữ liệu, xoay vòng). */
    suspend fun onNewToken(fcmToken: String) {
        if (tokenManager.getAccessToken() != null) register(fcmToken)
    }

    /** Gọi TRƯỚC khi xóa phiên: sau đó không còn token đăng nhập để gọi API. */
    suspend fun unregister() {
        if (tokenManager.getAccessToken().isNullOrBlank()) return  // already signed out: the call would only 401
        val fcm = fetchFcmToken() ?: return
        runCatching { api.removeToken(PushTokenDto(token = fcm)) }
    }

    private suspend fun register(fcmToken: String?) {
        if (fcmToken == null) return
        runCatching {
            api.registerToken(PushTokenDto(fcmToken, tokenManager.getDeviceId(), BuildConfig.VERSION_NAME))
        }.onFailure { Log.w(TAG, "register push token failed: ${it.javaClass.simpleName}") }
    }

    private suspend fun fetchFcmToken(): String? = try {
        suspendCancellableCoroutine { cont ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (cont.isActive) cont.resume(if (task.isSuccessful) task.result else null)
            }
        }
    } catch (e: IllegalStateException) {
        null // Firebase chưa khởi tạo (thiếu google-services.json)
    }

    private companion object {
        const val TAG = "PushToken"
    }
}

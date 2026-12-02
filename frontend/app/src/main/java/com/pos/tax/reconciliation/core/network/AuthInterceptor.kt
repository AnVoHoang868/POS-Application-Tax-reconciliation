package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * Gắn Bearer token và phát sự kiện toàn cục khi gặp 401/403 (mã lỗi đọc từ thân phản hồi,
 * không tiêu thụ thân nên các lớp sau vẫn đọc được).
 */
class AuthInterceptor @Inject constructor(
    private val tokenManager: TokenManager,
    private val eventBus: SessionEventBus
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = runBlocking { tokenManager.getAccessToken() }
        val request = chain.request().newBuilder().apply {
            if (!token.isNullOrBlank()) addHeader("Authorization", "Bearer $token")
        }.build()

        val response = chain.proceed(request)
        if ((response.code == 401 || response.code == 403) && !isCredentialEndpoint(request.url.encodedPath)) {
            publishEvent(response)
        }
        return response
    }

    /**
     * Đăng nhập/đăng ký trả 401/403 là lỗi nhập liệu, màn hình tự hiện ngay trong form; không phát sự kiện phiên.
     * Đăng ký/hủy token đẩy là việc nền, lỗi thì bỏ qua; nếu phát sự kiện thì đăng xuất lại gọi hủy token → lặp vô hạn.
     */
    private fun isCredentialEndpoint(path: String): Boolean =
        path.endsWith("/auth/login") || path.endsWith("/auth/register-store") ||
            path.contains("/devices/push-token")

    private fun publishEvent(response: Response) {
        val snippet = try {
            response.peekBody(PEEK_LIMIT_BYTES).string()
        } catch (e: Exception) {
            return
        }
        val env = ApiErrorParser.parse(snippet) ?: return
        val code = env.error?.code ?: return
        GlobalErrorMapper.map(response.code, code, env.message, env.error?.details)
            ?.let(eventBus::emit)
    }

    private companion object {
        const val PEEK_LIMIT_BYTES = 64L * 1024
    }
}

package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import app.cash.turbine.test
import io.mockk.CapturingSlot
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthInterceptorTest {

    private val tokenManager = mockk<TokenManager>()
    private val eventBus = SessionEventBus()
    private val interceptor = AuthInterceptor(tokenManager, eventBus)

    private fun mockChain(token: String?, statusCode: Int = 200, responseBodyJson: String = "{}"): Pair<Interceptor.Chain, CapturingSlot<Request>> {
        coEvery { tokenManager.getAccessToken() } returns token

        val chain = mockk<Interceptor.Chain>()
        val requestSlot = slot<Request>()

        val initialRequest = Request.Builder()
            .url("https://api.test.vn/api/v1/accounts")
            .build()
        every { chain.request() } returns initialRequest

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val response = Response.Builder()
            .request(initialRequest)
            .protocol(Protocol.HTTP_1_1)
            .code(statusCode)
            .message(if (statusCode == 200) "OK" else "Error")
            .body(responseBodyJson.toResponseBody(mediaType))
            .build()

        every { chain.proceed(capture(requestSlot)) } returns response
        return Pair(chain, requestSlot)
    }

    @Test
    fun `co token thi gan header Authorization Bearer`() {
        val (chain, requestSlot) = mockChain(token = "sample-token-123")
        interceptor.intercept(chain)

        assertEquals("Bearer sample-token-123", requestSlot.captured.header("Authorization"))
    }

    @Test
    fun `khong co token thi khong gan header Authorization`() {
        val (chain, requestSlot) = mockChain(token = null)
        interceptor.intercept(chain)

        assertNull(requestSlot.captured.header("Authorization"))
    }

    @Test
    fun `token rong hoac khoang trang thi khong gan header`() {
        val (chain, requestSlot) = mockChain(token = "   ")
        interceptor.intercept(chain)

        assertNull(requestSlot.captured.header("Authorization"))
    }

    @Test
    fun `loi 401 AUTH_TOKEN_EXPIRED phat su kien SessionEnded qua EventBus`() = runTest {
        val errorJson = """
            {
                "success": false,
                "error": { "code": "AUTH_TOKEN_EXPIRED", "message": "Phiên đăng nhập đã hết hạn" }
            }
        """.trimIndent()
        val (chain, _) = mockChain(token = "token", statusCode = 401, responseBodyJson = errorJson)

        eventBus.events.test {
            interceptor.intercept(chain)
            val event = awaitItem()
            assertTrue(event is SessionEvent.SessionEnded && event.code == "AUTH_TOKEN_EXPIRED")
        }
    }

    @Test
    fun `loi 401 AUTH_ACCOUNT_LOCKED phat su kien SessionEnded qua EventBus`() = runTest {
        val errorJson = """
            {
                "success": false,
                "error": { "code": "AUTH_ACCOUNT_LOCKED", "message": "Tài khoản bị khóa" }
            }
        """.trimIndent()
        val (chain, _) = mockChain(token = "token", statusCode = 401, responseBodyJson = errorJson)

        eventBus.events.test {
            interceptor.intercept(chain)
            val event = awaitItem()
            assertTrue(event is SessionEvent.SessionEnded && event.code == "AUTH_ACCOUNT_LOCKED")
        }
    }

    @Test
    fun `loi 403 PERMISSION_DENIED phat su kien PermissionDenied qua EventBus`() = runTest {
        val errorJson = """
            {
                "success": false,
                "error": { "code": "PERMISSION_DENIED", "message": "Không có quyền" }
            }
        """.trimIndent()
        val (chain, _) = mockChain(token = "token", statusCode = 403, responseBodyJson = errorJson)

        eventBus.events.test {
            interceptor.intercept(chain)
            val event = awaitItem()
            assertTrue(event is SessionEvent.PermissionDenied)
        }
    }
}

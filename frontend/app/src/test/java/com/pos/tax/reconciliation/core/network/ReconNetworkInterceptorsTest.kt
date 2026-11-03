package com.pos.tax.reconciliation.core.network

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Thời gian chờ đọc 60 giây chỉ cho lời gọi tải và ghi sao kê; log HTTP không in thân của đối soát (dữ liệu cá nhân). */
class ReconNetworkInterceptorsTest {

    private fun response(request: Request) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").build()

    private fun chainFor(request: Request): Interceptor.Chain {
        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.withReadTimeout(any(), any()) } returns chain
        every { chain.withWriteTimeout(any(), any()) } returns chain
        every { chain.proceed(any()) } answers { response(firstArg()) }
        return chain
    }

    @Test
    fun `loi goi mang the LongReadTimeout thi doc va ghi 60 giay`() {
        val request = Request.Builder().url("https://api.test.vn/api/v1/reconciliation/imports")
            .tag(LongReadTimeout::class.java, LongReadTimeout.Import).build()
        val chain = chainFor(request)
        ReadTimeoutInterceptor().intercept(chain)
        verify { chain.withReadTimeout(60, TimeUnit.SECONDS) }
        verify { chain.withWriteTimeout(60, TimeUnit.SECONDS) }
        verify { chain.proceed(request) }
    }

    @Test
    fun `loi goi khong the thi giu nguyen thoi gian cho chung`() {
        val request = Request.Builder().url("https://api.test.vn/api/v1/accounts").build()
        val chain = chainFor(request)
        ReadTimeoutInterceptor().intercept(chain)
        verify(exactly = 0) { chain.withReadTimeout(any(), any()) }
        verify(exactly = 0) { chain.withWriteTimeout(any(), any()) }
        verify { chain.proceed(request) }
    }

    @Test
    fun `thoi gian cho cua tai tep la 60 giay`() {
        assertEquals(60, LongReadTimeout.Import.seconds)
        assertEquals(60, LongReadTimeout().seconds)
    }

    @Test
    fun `duong dan doi soat va giao dich ngan hang la nhay cam`() {
        assertTrue(SensitiveAwareLoggingInterceptor.isSensitive("/api/v1/reconciliation/dashboard"))
        assertTrue(SensitiveAwareLoggingInterceptor.isSensitive("/api/v1/reconciliation/3f2a/resolve"))
        assertTrue(SensitiveAwareLoggingInterceptor.isSensitive("/reconciliation"))
        assertTrue(SensitiveAwareLoggingInterceptor.isSensitive("/api/v1/bank-transactions"))
        // Pha 3b: khoản quá hạn (tên người xác nhận) và nhập tay (nội dung, tên và tài khoản đối tác) cũng không ghi thân.
        assertTrue(SensitiveAwareLoggingInterceptor.isSensitive("/api/v1/reconciliation/unverified-payments"))
        assertTrue(SensitiveAwareLoggingInterceptor.isSensitive("/api/v1/bank-transactions/3f2a"))
        assertFalse(SensitiveAwareLoggingInterceptor.isSensitive("/api/v1/accounts"))
        assertFalse(SensitiveAwareLoggingInterceptor.isSensitive("/api/v1/expenses"))
        assertFalse(SensitiveAwareLoggingInterceptor.isSensitive("/api/v1/auth/login"))
    }

    @Test
    fun `duong dan nhay cam di qua bo ghi muc BASIC, khong qua bo ghi thân`() {
        val normal = mockk<HttpLoggingInterceptor>()
        val basic = mockk<HttpLoggingInterceptor>()
        every { normal.level } returns HttpLoggingInterceptor.Level.BODY
        val sensitive = Request.Builder().url("https://api.test.vn/api/v1/reconciliation/dashboard").build()
        val other = Request.Builder().url("https://api.test.vn/api/v1/accounts").build()
        every { basic.intercept(any()) } answers { response(firstArg<Interceptor.Chain>().request()) }
        every { normal.intercept(any()) } answers { response(firstArg<Interceptor.Chain>().request()) }
        val interceptor = SensitiveAwareLoggingInterceptor(normal, basic)

        interceptor.intercept(chainFor(sensitive))
        verify(exactly = 1) { basic.intercept(any()) }
        verify(exactly = 0) { normal.intercept(any()) }

        interceptor.intercept(chainFor(other))
        verify(exactly = 1) { normal.intercept(any()) }
    }

    @Test
    fun `ban phat hanh khong ghi log gi ca, ke ca duong dan doi soat`() {
        val normal = mockk<HttpLoggingInterceptor>()
        val basic = mockk<HttpLoggingInterceptor>()
        every { normal.level } returns HttpLoggingInterceptor.Level.NONE
        every { normal.intercept(any()) } answers { response(firstArg<Interceptor.Chain>().request()) }
        val request = Request.Builder().url("https://api.test.vn/api/v1/reconciliation/dashboard").build()
        SensitiveAwareLoggingInterceptor(normal, basic).intercept(chainFor(request))
        verify(exactly = 1) { normal.intercept(any()) }
        verify(exactly = 0) { basic.intercept(any()) }
    }
}

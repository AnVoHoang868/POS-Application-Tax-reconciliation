package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.data.remote.api.TaxApiService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Invocation
import java.util.concurrent.TimeUnit

class LongTimeoutInterceptorTest {

    private fun requestFor(methodName: String): Request {
        val method = TaxApiService::class.java.declaredMethods.first { it.name == methodName }
        return Request.Builder().url("http://localhost/x")
            .tag(Invocation::class.java, Invocation.of(method, emptyList<Any>()))
            .build()
    }

    @Test
    fun `endpoint tai tep co timeout doc 60 giay`() {
        assertEquals(60, LongTimeoutInterceptor.readSecondsOf(requestFor("einvoiceFile")))
    }

    @Test
    fun `endpoint khac khong bi doi timeout chung`() {
        assertNull(LongTimeoutInterceptor.readSecondsOf(requestFor("einvoice")))
        assertNull(LongTimeoutInterceptor.readSecondsOf(Request.Builder().url("http://localhost/x").build()))
    }

    @Test
    fun `interceptor chi dat withReadTimeout cho request co LongTimeout`() {
        val response = mockk<Response>()
        val longReq = requestFor("einvoiceFile")
        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns longReq
        every { chain.withReadTimeout(60, TimeUnit.SECONDS) } returns chain
        every { chain.proceed(longReq) } returns response
        LongTimeoutInterceptor().intercept(chain)
        verify { chain.withReadTimeout(60, TimeUnit.SECONDS) }

        val normalReq = requestFor("einvoice")
        val chain2 = mockk<Interceptor.Chain>()
        every { chain2.request() } returns normalReq
        every { chain2.proceed(normalReq) } returns response
        LongTimeoutInterceptor().intercept(chain2)
        verify(exactly = 0) { chain2.withReadTimeout(any(), any()) }
    }
}

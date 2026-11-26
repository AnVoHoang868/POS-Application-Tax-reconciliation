package com.pos.tax.reconciliation.core.network

import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.Invocation
import java.util.concurrent.TimeUnit

/** Thời gian chờ đọc cho endpoint tải tệp (nhà cung cấp hóa đơn có thể mất 14-17 giây). */
const val FILE_READ_TIMEOUT_SECONDS = 60

/**
 * Đánh dấu một hàm Retrofit cần thời gian chờ đọc dài hơn mức chung của [okhttp3.OkHttpClient];
 * các API khác giữ nguyên timeout chung.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class LongTimeout(val readSeconds: Int = FILE_READ_TIMEOUT_SECONDS)

/** Áp [LongTimeout] cho từng request theo annotation trên hàm Retrofit (qua [Invocation] tag). */
class LongTimeoutInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val seconds = readSecondsOf(chain.request())
        return if (seconds != null) {
            chain.withReadTimeout(seconds, TimeUnit.SECONDS).proceed(chain.request())
        } else {
            chain.proceed(chain.request())
        }
    }

    companion object {
        /** Số giây chờ đọc riêng của request, null nếu dùng timeout chung. */
        fun readSecondsOf(request: okhttp3.Request): Int? =
            request.tag(Invocation::class.java)?.method()?.getAnnotation(LongTimeout::class.java)?.readSeconds
    }
}

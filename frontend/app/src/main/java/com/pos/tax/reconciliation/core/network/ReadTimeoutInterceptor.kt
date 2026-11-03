package com.pos.tax.reconciliation.core.network

import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * Thẻ gắn vào một lời gọi Retrofit (tham số `@Tag`) để lời gọi đó dùng thời gian chờ đọc và ghi dài hơn
 * (m10-spec 11: POST /reconciliation/imports chờ 60 giây). Thời gian chờ chung của ứng dụng giữ nguyên 15 giây.
 */
data class LongReadTimeout(val seconds: Int = DEFAULT_SECONDS) {
    companion object {
        const val DEFAULT_SECONDS = 60
        val Import = LongReadTimeout(DEFAULT_SECONDS)
    }
}

/**
 * Nới thời gian chờ chỉ cho những lời gọi mang thẻ [LongReadTimeout]; mọi lời gọi khác đi qua không đổi.
 * Đặt trước bộ ghi log để chỉ ảnh hưởng thời gian chờ, không ảnh hưởng nội dung ghi log.
 */
class ReadTimeoutInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val tag = request.tag(LongReadTimeout::class.java) ?: return chain.proceed(request)
        return chain
            .withReadTimeout(tag.seconds, TimeUnit.SECONDS)
            .withWriteTimeout(tag.seconds, TimeUnit.SECONDS)
            .proceed(request)
    }
}

package com.pos.tax.reconciliation.core.network

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Bộ ghi log HTTP của bản debug nhưng KHÔNG in thân (và header) phản hồi của đối soát ngân hàng: phản hồi chứa tên đối
 * tác, nội dung chuyển khoản, số dư (m10-spec 8: không ghi vào log). Đường dẫn nhạy cảm chỉ ghi dòng yêu cầu và mã
 * trả về (mức BASIC); các đường dẫn khác ghi theo mức đã cấu hình.
 */
class SensitiveAwareLoggingInterceptor(
    private val normal: HttpLoggingInterceptor,
    private val basic: HttpLoggingInterceptor = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response =
        if (normal.level != HttpLoggingInterceptor.Level.NONE && isSensitive(chain.request().url.encodedPath)) {
            basic.intercept(chain)
        } else {
            normal.intercept(chain)
        }

    companion object {
        /** Đường dẫn (có hoặc không có tiền tố `/api/v1`) thuộc đối soát ngân hàng. */
        fun isSensitive(encodedPath: String): Boolean {
            val segments = encodedPath.split('/').filter { it.isNotEmpty() }
            return segments.any { it == "reconciliation" || it == "bank-transactions" }
        }
    }
}

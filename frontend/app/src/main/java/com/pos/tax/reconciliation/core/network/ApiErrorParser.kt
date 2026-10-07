package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/** Đọc khung lỗi từ thân phản hồi 4xx/5xx. Không ném ngoại lệ: thân không phải JSON thì trả null. */
object ApiErrorParser {
    private val adapter by lazy {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val type = Types.newParameterizedType(ApiEnvelope::class.java, Any::class.java)
        moshi.adapter<ApiEnvelope<Any>>(type)
    }

    fun parse(body: String?): ApiEnvelope<Any>? {
        if (body.isNullOrBlank()) return null
        return try {
            adapter.fromJson(body)
        } catch (e: Exception) {
            null
        }
    }
}

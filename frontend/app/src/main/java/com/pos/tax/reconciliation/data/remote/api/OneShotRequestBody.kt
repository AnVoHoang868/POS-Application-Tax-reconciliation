package com.pos.tax.reconciliation.data.remote.api

import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink

/**
 * Bọc một [RequestBody] và khai báo `isOneShot = true`. HttpLoggingInterceptor (mức BODY) khi gặp thân one-shot chỉ ghi
 * "(one-shot body omitted)" thay vì in nội dung, nên tên tệp (Content-Disposition) và nội dung sao kê không lọt vào log.
 */
class OneShotRequestBody(private val delegate: RequestBody) : RequestBody() {
    override fun contentType(): MediaType? = delegate.contentType()
    override fun contentLength(): Long = delegate.contentLength()
    override fun writeTo(sink: BufferedSink) = delegate.writeTo(sink)
    override fun isOneShot(): Boolean = true
}

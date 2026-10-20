package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.BuildConfig

private val mediaOrigin: String = BuildConfig.BASE_URL.substringBefore("/api/").trimEnd('/')

/** Máy chủ trả đường dẫn tương đối (/media/...): ghép với địa chỉ gốc rút từ BASE_URL (bỏ /api/v1/). */
fun resolveMediaUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return if (url.startsWith("http://") || url.startsWith("https://")) url
    else mediaOrigin + "/" + url.trimStart('/')
}

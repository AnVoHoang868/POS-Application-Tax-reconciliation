package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Lô mới khai báo trên dòng phiếu tồn đầu kỳ của hàng theo dõi hạn dùng. */
@JsonClass(generateAdapter = true)
data class NewBatchRequestDto(
    @Json(name = "batch_code") val batchCode: String,
    /** yyyy-MM-dd. */
    @Json(name = "expiry_date") val expiryDate: String
)

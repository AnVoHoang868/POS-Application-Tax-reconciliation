package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CancelAdjustmentRequestDto(@Json(name = "reason") val reason: String? = null)

package com.pos.tax.reconciliation.data.remote.dto.returns

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class RejectReturnRequestDto(@Json(name = "reason") val reason: String)

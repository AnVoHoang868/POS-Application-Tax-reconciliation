package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentStatus
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentSummary
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AdjustmentSummaryDto(
    @Json(name = "id") val id: String,
    @Json(name = "adjustment_code") val adjustmentCode: String = "",
    @Json(name = "adjustment_type") val adjustmentType: String = "COUNT",
    @Json(name = "status") val status: String = "DRAFT",
    @Json(name = "reason") val reason: String? = null,
    @Json(name = "created_by") val createdBy: String = "",
    @Json(name = "created_by_name") val createdByName: String? = null,
    @Json(name = "adjustment_time") val adjustmentTime: String? = null,
    @Json(name = "approved_at") val approvedAt: String? = null,
    @Json(name = "line_count") val lineCount: Int = 0
) {
    fun toDomain() = AdjustmentSummary(
        id = id, adjustmentCode = adjustmentCode, adjustmentType = AdjustmentType.fromCode(adjustmentType),
        status = AdjustmentStatus.fromCode(status), reason = reason, createdBy = createdBy,
        createdByName = createdByName, adjustmentTime = adjustmentTime, approvedAt = approvedAt, lineCount = lineCount
    )
}

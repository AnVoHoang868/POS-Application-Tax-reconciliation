package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentStatus
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentSummary
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Phiếu kiểm kê đầy đủ. */
@JsonClass(generateAdapter = true)
data class AdjustmentDto(
    @Json(name = "id") val id: String,
    @Json(name = "adjustment_code") val adjustmentCode: String = "",
    @Json(name = "adjustment_type") val adjustmentType: String = "COUNT",
    @Json(name = "status") val status: String = "DRAFT",
    @Json(name = "reason") val reason: String? = null,
    @Json(name = "created_by") val createdBy: String = "",
    @Json(name = "created_by_name") val createdByName: String? = null,
    @Json(name = "adjustment_time") val adjustmentTime: String? = null,
    @Json(name = "approved_at") val approvedAt: String? = null,
    @Json(name = "line_count") val lineCount: Int = 0,
    @Json(name = "approved_by") val approvedBy: String? = null,
    @Json(name = "cancelled_by") val cancelledBy: String? = null,
    @Json(name = "cancelled_at") val cancelledAt: String? = null,
    @Json(name = "cancel_reason") val cancelReason: String? = null,
    @Json(name = "lines") val lines: List<AdjustmentLineDto> = emptyList()
) {
    fun toDomain() = StockAdjustment(
        summary = AdjustmentSummary(
            id = id, adjustmentCode = adjustmentCode, adjustmentType = AdjustmentType.fromCode(adjustmentType),
            status = AdjustmentStatus.fromCode(status), reason = reason, createdBy = createdBy,
            createdByName = createdByName, adjustmentTime = adjustmentTime, approvedAt = approvedAt,
            lineCount = lines.size
        ),
        approvedBy = approvedBy, cancelledBy = cancelledBy, cancelledAt = cancelledAt, cancelReason = cancelReason,
        lines = lines.map { it.toDomain() }
    )
}

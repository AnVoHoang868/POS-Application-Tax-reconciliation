package com.pos.tax.reconciliation.data.remote.dto.reconciliation

import com.pos.tax.reconciliation.domain.model.reconciliation.SavedColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementDateFormat
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementThousandSeparator
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/*
 * Hợp đồng JSON của GET/PUT /reconciliation/import-mapping (m10-spec 7.6.6; backend schemas.py::SavedMapping).
 * Chịu trường lạ và trường thiếu. Khóa cột lạ hoặc giá trị lạ bị bỏ qua khi đổi sang domain (không làm hỏng việc gợi ý).
 */

/** Thân PUT: `mapping` là ĐỐI TƯỢNG JSON (khác `POST imports`, nơi `mapping` là chuỗi trong form). */
@JsonClass(generateAdapter = true)
data class SaveMappingRequestDto(
    @Json(name = "account_id") val accountId: String,
    @Json(name = "mapping") val mapping: Map<String, Any?>
)

@JsonClass(generateAdapter = true)
data class SavedMappingDto(
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "profile") val profile: String? = null,
    @Json(name = "columns") val columns: Map<String, String>? = null,
    @Json(name = "date_formats") val dateFormats: List<String>? = null,
    @Json(name = "amount_mode") val amountMode: String? = null,
    @Json(name = "thousand_separator") val thousandSeparator: String? = null,
    @Json(name = "confirmed_at") val confirmedAt: String? = null,
    @Json(name = "confirmed_by") val confirmedBy: String? = null
) {
    fun toDomain() = SavedColumnMapping(
        accountId = accountId,
        profile = profile,
        columns = columns.orEmpty().mapNotNull { (key, label) ->
            StatementColumnField.fromKey(key)?.let { it to label }
        }.toMap(),
        amountMode = StatementAmountMode.fromCode(amountMode),
        dateFormat = dateFormats?.firstNotNullOfOrNull(StatementDateFormat::fromPattern),
        thousandSeparator = StatementThousandSeparator.fromSymbol(thousandSeparator)
    )
}

package com.pos.tax.reconciliation.data.remote.dto.importreceipt

import com.pos.tax.reconciliation.domain.model.importreceipt.ImportSupplierRef
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ImportSupplierRefDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String
) {
    fun toDomain() = ImportSupplierRef(id, name)
}

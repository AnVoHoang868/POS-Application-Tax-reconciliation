package com.pos.tax.reconciliation.data.remote.dto.importreceipt

import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDetail
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptStatus
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** GET /import-receipts/{id}: các trường của phiếu cộng dòng hàng và khoản nợ. */
@JsonClass(generateAdapter = true)
data class ImportReceiptDetailDto(
    @Json(name = "id") val id: String,
    @Json(name = "receipt_code") val receiptCode: String,
    @Json(name = "supplier") val supplier: ImportSupplierRefDto,
    @Json(name = "import_time") val importTime: String? = null,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "debt_amount") val debtAmount: Long = 0L,
    @Json(name = "debt_remain_amount") val debtRemainAmount: Long = 0L,
    @Json(name = "debt_status") val debtStatus: String? = null,
    @Json(name = "account_id") val accountId: String? = null,
    @Json(name = "supplier_debt_id") val supplierDebtId: String? = null,
    @Json(name = "status") val status: String = "",
    @Json(name = "note") val note: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "cancelled_at") val cancelledAt: String? = null,
    @Json(name = "cancel_reason") val cancelReason: String? = null,
    @Json(name = "lines") val lines: List<ImportReceiptLineDto> = emptyList(),
    @Json(name = "debt") val debt: ImportReceiptDebtDto? = null
) {
    fun toDomain() = ImportReceiptDetail(
        receipt = ImportReceipt(
            id = id, receiptCode = receiptCode, supplier = supplier.toDomain(), importTime = importTime,
            totalAmount = totalAmount, paidAmount = paidAmount, debtAmount = debtAmount,
            debtRemainAmount = debtRemainAmount, debtStatus = debtStatus,
            accountId = accountId, supplierDebtId = supplierDebtId,
            status = ImportReceiptStatus.fromCode(status), note = note, createdAt = createdAt,
            cancelledAt = cancelledAt, cancelReason = cancelReason
        ),
        lines = lines.map { it.toDomain() },
        debt = debt?.toDomain()
    )
}

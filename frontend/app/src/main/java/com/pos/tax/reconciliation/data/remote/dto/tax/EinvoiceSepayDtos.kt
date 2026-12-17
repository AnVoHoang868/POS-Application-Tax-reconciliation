package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.domain.model.tax.AccountSelection
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceUsage
import com.pos.tax.reconciliation.domain.model.tax.MismatchItem
import com.pos.tax.reconciliation.domain.model.tax.MismatchReason
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccount
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccounts
import com.pos.tax.reconciliation.domain.model.tax.ProviderTemplate
import com.pos.tax.reconciliation.domain.model.tax.ReconciliationReport
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * Khóa SePay gửi một lần bằng `PUT /registration/credentials`. Không phải data class và [toString] che giá trị để
 * khóa bí mật không lọt vào log hay báo lỗi; không lưu đối tượng này ở đâu.
 */
@JsonClass(generateAdapter = true)
class CredentialsRequestDto(
    @Json(name = "client_id") val clientId: String,
    @Json(name = "client_secret") val clientSecret: String
) {
    override fun toString(): String = "CredentialsRequestDto(***)"
}

/** Body tùy chọn của `POST /registration`: chọn tài khoản, mẫu và ký hiệu. */
@JsonClass(generateAdapter = true)
data class AccountSelectionRequestDto(
    @Json(name = "provider_account_id") val providerAccountId: String,
    @Json(name = "template_code") val templateCode: String,
    @Json(name = "invoice_series") val invoiceSeries: String,
    @Json(name = "seller_store_xid") val sellerStoreXid: String? = null
) {
    companion object {
        fun from(selection: AccountSelection) = AccountSelectionRequestDto(
            selection.accountId, selection.templateCode, selection.invoiceSeries, selection.sellerStoreXid
        )
    }
}

@JsonClass(generateAdapter = true)
data class ProviderTemplateDto(
    @Json(name = "template_code") val templateCode: String = "",
    @Json(name = "invoice_series") val invoiceSeries: String = "",
    @Json(name = "invoice_label") val invoiceLabel: String = ""
) {
    fun toDomain() = ProviderTemplate(templateCode, invoiceSeries, invoiceLabel)
}

@JsonClass(generateAdapter = true)
data class ProviderAccountDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "provider") val provider: String = "",
    @Json(name = "active") val active: Boolean = false,
    @Json(name = "tax_authority_approved_date") val approvedDate: String? = null,
    @Json(name = "templates") val templates: List<ProviderTemplateDto> = emptyList()
) {
    fun toDomain() = ProviderAccount(id, provider, active, approvedDate, templates.map { it.toDomain() })
}

@JsonClass(generateAdapter = true)
data class ProviderAccountsDto(
    @Json(name = "accounts") val accounts: List<ProviderAccountDto> = emptyList(),
    @Json(name = "quota_remaining") val quotaRemaining: Int? = null
) {
    fun toDomain() = ProviderAccounts(accounts.map { it.toDomain() }, quotaRemaining)
}

@JsonClass(generateAdapter = true)
data class UsageDto(
    @Json(name = "quota_remaining") val quotaRemaining: Int = 0,
    @Json(name = "checked_at") val checkedAt: String? = null
) {
    fun toDomain() = EinvoiceUsage(quotaRemaining, checkedAt)
}

@JsonClass(generateAdapter = true)
data class MismatchItemDto(
    @Json(name = "reason") val reason: String = "",
    @Json(name = "einvoice_id") val einvoiceId: String? = null,
    @Json(name = "invoice_id") val invoiceId: String? = null,
    @Json(name = "invoice_code") val invoiceCode: String? = null,
    @Json(name = "provider_ref") val providerRef: String? = null,
    @Json(name = "pos_amount") val posAmount: Long? = null,
    @Json(name = "provider_amount") val providerAmount: Long? = null
) {
    fun toDomain() = MismatchItem(
        reason = MismatchReason.fromCode(reason), reasonCode = reason, invoiceId = invoiceId, invoiceCode = invoiceCode,
        providerRef = providerRef, posAmount = posAmount, providerAmount = providerAmount, einvoiceId = einvoiceId
    )
}

@JsonClass(generateAdapter = true)
data class ReconciliationDto(
    @Json(name = "tax_year") val taxYear: Int = 0,
    @Json(name = "quarter") val quarter: Int = 0,
    @Json(name = "pos_revenue") val posRevenue: Long = 0,
    @Json(name = "einvoice_total") val einvoiceTotal: Long? = null,
    @Json(name = "difference") val difference: Long? = null,
    @Json(name = "truncated") val truncated: Boolean = false,
    @Json(name = "item_count") val itemCount: Int = 0,
    @Json(name = "items") val items: List<MismatchItemDto> = emptyList(),
    @Json(name = "registered_since") val registeredSince: String? = null
) {
    /** Tổng và chênh lệch giữ null khi danh sách bị cắt: không tự tính lại. */
    fun toDomain() = ReconciliationReport(
        taxYear = taxYear, quarter = quarter, posRevenue = posRevenue, einvoiceTotal = einvoiceTotal,
        difference = difference, truncated = truncated, itemCount = itemCount, items = items.map { it.toDomain() },
        registeredSince = registeredSince
    )
}

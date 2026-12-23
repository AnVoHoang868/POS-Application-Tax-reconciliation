package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.network.safeApiCallBinary
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.TaxApiService
import com.pos.tax.reconciliation.data.remote.dto.tax.DeclarationRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.FinalizeRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.ManualInputsDto
import com.pos.tax.reconciliation.data.remote.dto.tax.SubmittedRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.TaxProfileUpdateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.AccountSelectionRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.CredentialsRequestDto
import com.pos.tax.reconciliation.domain.model.tax.AccountSelection
import com.pos.tax.reconciliation.domain.model.tax.Book
import com.pos.tax.reconciliation.domain.model.tax.NoticeHalf
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFile
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceUsage
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccounts
import com.pos.tax.reconciliation.domain.model.tax.ReconciliationReport
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
import com.pos.tax.reconciliation.data.remote.dto.tax.AdjustInfoRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.ReplaceEinvoiceRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.EinvoiceBuyerDto
import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
import com.pos.tax.reconciliation.domain.model.pos.BuyerRules
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDetail
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFilter
import com.pos.tax.reconciliation.domain.model.tax.EinvoicePage
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.MissingReport
import com.pos.tax.reconciliation.domain.model.tax.RetryAction
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.ExportedTaxFile
import com.pos.tax.reconciliation.domain.model.tax.ManualInputs
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxProfile
import com.pos.tax.reconciliation.domain.model.tax.TaxProfileUpdate
import com.pos.tax.reconciliation.domain.model.tax.TaxSummary
import com.pos.tax.reconciliation.domain.repository.TaxRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TaxRepositoryImpl @Inject constructor(
    private val api: TaxApiService
) : TaxRepository {

    override suspend fun summary(year: Int): AppResult<TaxSummary> =
        safeApiCall { api.summary(year) }.map { it.toDomain() }

    override suspend fun profile(year: Int): AppResult<TaxProfile> =
        safeApiCall { api.profile(year) }.map { it.toDomain() }

    override suspend fun saveProfile(year: Int, update: TaxProfileUpdate): AppResult<TaxProfile> =
        safeApiCall {
            api.saveProfile(
                year,
                TaxProfileUpdateRequestDto(
                    pitMethod = update.pitMethod.code,
                    priorYearRevenue = update.priorYearRevenue,
                    businessStartDate = update.businessStartDate?.toIso(),
                    locationCode = update.locationCode,
                    provisionalMode = update.provisionalMode.code,
                    vatReductionEnabled = update.vatReductionEnabled,
                    pitReductionEnabled = update.pitReductionEnabled
                )
            )
        }.map { it.toDomain() }

    override suspend fun declarations(filter: DeclarationFilter, cursor: String?): AppResult<DeclarationPage> =
        safeApiCall {
            api.declarations(
                taxYear = filter.taxYear,
                periodType = filter.periodType?.code,
                status = filter.status?.code,
                limit = DECLARATION_PAGE_SIZE,
                cursor = cursor
            )
        }.map { it.toDomain() }

    override suspend fun declaration(id: String): AppResult<TaxDeclaration> =
        safeApiCall { api.declaration(id) }.map { it.toDomain() }

    override suspend fun previewDeclaration(spec: DeclarationSpecParams, manual: ManualInputs?): AppResult<TaxDeclaration> =
        safeApiCall { api.preview(spec.toRequest(manual)) }.map { it.toDomain() }

    override suspend fun createDeclaration(spec: DeclarationSpecParams, manual: ManualInputs?): AppResult<DraftResult> {
        var httpCode = 0
        return safeApiCall { api.createDeclaration(spec.toRequest(manual)).also { httpCode = it.code() } }
            .map { DraftResult(it.toDomain(), created = httpCode == HTTP_CREATED) }
    }

    override suspend fun finalizeDeclaration(id: String, inputsHash: String): AppResult<TaxDeclaration> =
        safeApiCall { api.finalizeDeclaration(id, FinalizeRequestDto(inputsHash)) }.map { it.toDomain() }

    override suspend fun amendDeclaration(id: String): AppResult<TaxDeclaration> =
        safeApiCall { api.amendDeclaration(id) }.map { it.toDomain() }

    override suspend fun markSubmitted(id: String, submittedAtIso: String, submissionRef: String): AppResult<TaxDeclaration> =
        safeApiCall { api.markSubmitted(id, SubmittedRequestDto(submittedAtIso, submissionRef)) }.map { it.toDomain() }

    override suspend fun declarationOverpaid(id: String): AppResult<Long> =
        safeApiCall { api.declarationOverpaid(id) }.map { it.total }

    override suspend fun noticeHalves(id: String): AppResult<List<NoticeHalf>> =
        safeApiCall { api.noticePeriods(id) }.map { dto -> dto.periods.map { NoticeHalf(it.half, it.label, it.dueDate) } }

    override suspend fun exportDeclaration(
        id: String, word: Boolean, pitReduction: Boolean, overpaidAction: String?, half: Int?
    ): AppResult<ExportedTaxFile> {
        val format = when {
            pitReduction -> "docx_pit_reduction"
            word -> "docx"
            else -> "xlsx"
        }
        val extension = if (format == "xlsx") "xlsx" else "docx"
        return safeApiCallBinary { api.exportDeclaration(id, format, overpaidAction, half) }
            .map { ExportedTaxFile(it.fileName ?: "tokhai.$extension", it.bytes) }
    }

    override suspend fun einvoices(filter: EinvoiceFilter, cursor: String?): AppResult<EinvoicePage> =
        safeApiCall {
            api.einvoices(status = filter.status?.code, kind = filter.kind?.code, limit = EINVOICE_PAGE_SIZE, cursor = cursor)
        }.map { it.toDomain() }

    override suspend fun einvoice(id: String): AppResult<EinvoiceDetail> =
        safeApiCall { api.einvoice(id) }.map { it.toDomain() }

    override suspend fun retryEinvoice(id: String): AppResult<RetryAction> =
        safeApiCall { api.retryEinvoice(id) }.map { it.toAction() }

    override suspend fun replaceEinvoice(id: String, replacementId: String, buyer: BuyerParams?): AppResult<EinvoiceDetail> =
        safeApiCall { api.replaceEinvoice(id, ReplaceEinvoiceRequestDto(replacementId, buyer?.toDto())) }.map { it.toDomain() }

    override suspend fun adjustInfoEinvoice(id: String, adjustmentId: String, buyer: BuyerParams, note: String): AppResult<EinvoiceDetail> =
        safeApiCall { api.adjustInfoEinvoice(id, AdjustInfoRequestDto(adjustmentId, buyer.toDto(), note)) }.map { it.toDomain() }

    override suspend fun missingEinvoices(from: VnDate, to: VnDate): AppResult<MissingReport> =
        safeApiCall { api.missingEinvoices(from.toIso(), to.toIso()) }.map { it.toDomain() }

    override suspend fun einvoiceRegistration(): AppResult<EinvoiceRegistration> =
        safeApiCall { api.einvoiceRegistration() }.map { it.toDomain() }

    override suspend fun registerEinvoice(): AppResult<EinvoiceRegistration> =
        safeApiCall { api.registerEinvoice() }.map { it.toDomain() }

    override suspend fun saveEinvoiceCredentials(clientId: String, clientSecret: String): AppResult<EinvoiceRegistration> =
        safeApiCall { api.saveEinvoiceCredentials(CredentialsRequestDto(clientId, clientSecret)) }.map { it.toDomain() }

    override suspend fun deleteEinvoiceCredentials(): AppResult<EinvoiceRegistration> =
        safeApiCall { api.deleteEinvoiceCredentials() }.map { it.toDomain() }

    override suspend fun selectEinvoiceAccount(selection: AccountSelection): AppResult<EinvoiceRegistration> =
        safeApiCall { api.selectEinvoiceAccount(AccountSelectionRequestDto.from(selection)) }.map { it.toDomain() }

    override suspend fun einvoiceProviderAccounts(): AppResult<ProviderAccounts> =
        safeApiCall { api.einvoiceProviderAccounts() }.map { it.toDomain() }

    override suspend fun einvoiceUsage(): AppResult<EinvoiceUsage> =
        safeApiCall { api.einvoiceUsage() }.map { it.toDomain() }

    override suspend fun einvoiceReconciliation(taxYear: Int, quarter: Int): AppResult<ReconciliationReport> =
        safeApiCall { api.einvoiceReconciliation(taxYear, quarter) }.map { it.toDomain() }

    override suspend fun downloadEinvoiceFile(id: String, kind: EinvoiceFileKind): AppResult<EinvoiceFile> =
        safeApiCallBinary { api.einvoiceFile(id, kind.code) }.map { EinvoiceFile(kind, it.fileName, it.bytes) }

    override suspend fun book(code: String, from: VnDate, to: VnDate, limit: Int): AppResult<Book> =
        safeApiCall { api.book(code, from.toIso(), to.toIso(), limit) }.map { it.toDomain() }

    override suspend fun exportBook(code: String, from: VnDate, to: VnDate): AppResult<ExportedTaxFile> =
        safeApiCallBinary { api.bookXlsx(code, from.toIso(), to.toIso()) }
            .map { ExportedTaxFile(it.fileName ?: "so-${code.lowercase()}-${from.toIso()}-${to.toIso()}.xlsx", it.bytes) }

    /** `manual_inputs` chỉ gửi khi có (quyết toán); loại khác máy chủ từ chối. */
    private fun DeclarationSpecParams.toRequest(manual: ManualInputs?) = DeclarationRequestDto(
        taxYear = taxYear,
        periodType = periodType.code,
        periodNo = periodNo,
        manualInputs = manual?.let { ManualInputsDto(it.pitProvisionalPaid, it.disasterReduction) }
    )

    private companion object {
        const val HTTP_CREATED = 201
        /** Số tờ khai mỗi trang (keyset); máy chủ cho phép tới MAX_LIMIT. */
        const val DECLARATION_PAGE_SIZE = 50
        /** Số hóa đơn điện tử mỗi trang (keyset). */
        const val EINVOICE_PAGE_SIZE = 50
    }
}

private fun BuyerParams.toDto() = EinvoiceBuyerDto(
    type = type, name = name.trim(), taxCode = taxCode?.let { BuyerRules.normalizeTaxCode(it) },
    address = address?.trim()?.takeIf { it.isNotEmpty() }, email = email?.trim()?.takeIf { it.isNotEmpty() },
    contactName = contactName?.trim()?.takeIf { it.isNotEmpty() }, phone = phone?.trim()?.takeIf { it.isNotEmpty() }
)

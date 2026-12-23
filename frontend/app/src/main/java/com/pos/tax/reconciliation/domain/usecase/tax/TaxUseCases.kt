package com.pos.tax.reconciliation.domain.usecase.tax

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.Book
import com.pos.tax.reconciliation.domain.model.tax.NoticeHalf
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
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

class GetTaxSummaryUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(year: Int): AppResult<TaxSummary> = repository.summary(year)
}

class GetTaxProfileUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(year: Int): AppResult<TaxProfile> = repository.profile(year)
}

class SaveTaxProfileUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(year: Int, update: TaxProfileUpdate): AppResult<TaxProfile> =
        repository.saveProfile(year, update)
}

class GetTaxDeclarationsUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(filter: DeclarationFilter, cursor: String? = null): AppResult<DeclarationPage> =
        repository.declarations(filter, cursor)
}

class GetTaxDeclarationUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String): AppResult<TaxDeclaration> = repository.declaration(id)
}

class PreviewTaxDeclarationUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(spec: DeclarationSpecParams, manual: ManualInputs? = null): AppResult<TaxDeclaration> =
        repository.previewDeclaration(spec, manual)
}

class CreateTaxDeclarationUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(spec: DeclarationSpecParams, manual: ManualInputs? = null): AppResult<DraftResult> =
        repository.createDeclaration(spec, manual)
}

class FinalizeTaxDeclarationUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String, inputsHash: String): AppResult<TaxDeclaration> =
        repository.finalizeDeclaration(id, inputsHash)
}

class AmendTaxDeclarationUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String): AppResult<TaxDeclaration> = repository.amendDeclaration(id)
}

class MarkTaxDeclarationSubmittedUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String, submittedAtIso: String, submissionRef: String): AppResult<TaxDeclaration> =
        repository.markSubmitted(id, submittedAtIso, submissionRef)
}

class ExportTaxDeclarationUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(
        id: String, word: Boolean, pitReduction: Boolean = false, overpaidAction: String? = null, half: Int? = null
    ): AppResult<ExportedTaxFile> = repository.exportDeclaration(id, word, pitReduction, overpaidAction, half)
}

class GetNoticeHalvesUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String): AppResult<List<NoticeHalf>> = repository.noticeHalves(id)
}

class GetDeclarationOverpaidUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String): AppResult<Long> = repository.declarationOverpaid(id)
}

class GetEinvoicesUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(filter: EinvoiceFilter, cursor: String? = null): AppResult<EinvoicePage> =
        repository.einvoices(filter, cursor)
}

class GetEinvoiceUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String): AppResult<EinvoiceDetail> = repository.einvoice(id)
}

class RetryEinvoiceUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String): AppResult<RetryAction> = repository.retryEinvoice(id)
}

class ReplaceEinvoiceUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String, replacementId: String, buyer: BuyerParams?): AppResult<EinvoiceDetail> =
        repository.replaceEinvoice(id, replacementId, buyer)
}

class AdjustInfoEinvoiceUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String, adjustmentId: String, buyer: BuyerParams, note: String): AppResult<EinvoiceDetail> =
        repository.adjustInfoEinvoice(id, adjustmentId, buyer, note)
}

class GetMissingEinvoicesUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(from: VnDate, to: VnDate): AppResult<MissingReport> = repository.missingEinvoices(from, to)
}

class GetEinvoiceRegistrationUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(): AppResult<EinvoiceRegistration> = repository.einvoiceRegistration()
}

class RegisterEinvoiceUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(): AppResult<EinvoiceRegistration> = repository.registerEinvoice()
}

class GetBookUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(code: String, from: VnDate, to: VnDate, limit: Int): AppResult<Book> =
        repository.book(code, from, to, limit)
}

class ExportBookUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(code: String, from: VnDate, to: VnDate): AppResult<ExportedTaxFile> =
        repository.exportBook(code, from, to)
}

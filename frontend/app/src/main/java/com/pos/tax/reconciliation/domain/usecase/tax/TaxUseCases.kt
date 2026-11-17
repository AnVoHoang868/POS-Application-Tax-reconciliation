package com.pos.tax.reconciliation.domain.usecase.tax

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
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
    suspend operator fun invoke(id: String): AppResult<ExportedTaxFile> = repository.exportDeclaration(id)
}

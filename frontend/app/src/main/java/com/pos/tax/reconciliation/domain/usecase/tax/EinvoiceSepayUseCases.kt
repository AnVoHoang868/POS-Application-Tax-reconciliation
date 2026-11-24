package com.pos.tax.reconciliation.domain.usecase.tax

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.AccountSelection
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFile
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceUsage
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccounts
import com.pos.tax.reconciliation.domain.model.tax.ReconciliationReport
import com.pos.tax.reconciliation.domain.repository.TaxRepository
import javax.inject.Inject

/** M11 SePay: nhập, xóa khóa; chọn tài khoản; hạn ngạch; đối chiếu; tải tệp. */
class SaveEinvoiceCredentialsUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(clientId: String, clientSecret: String): AppResult<EinvoiceRegistration> =
        repository.saveEinvoiceCredentials(clientId, clientSecret)
}

class DeleteEinvoiceCredentialsUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(): AppResult<EinvoiceRegistration> = repository.deleteEinvoiceCredentials()
}

class SelectEinvoiceAccountUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(selection: AccountSelection): AppResult<EinvoiceRegistration> =
        repository.selectEinvoiceAccount(selection)
}

class GetEinvoiceProviderAccountsUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(): AppResult<ProviderAccounts> = repository.einvoiceProviderAccounts()
}

class GetEinvoiceUsageUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(): AppResult<EinvoiceUsage> = repository.einvoiceUsage()
}

class GetEinvoiceReconciliationUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(taxYear: Int, quarter: Int): AppResult<ReconciliationReport> =
        repository.einvoiceReconciliation(taxYear, quarter)
}

class DownloadEinvoiceFileUseCase @Inject constructor(private val repository: TaxRepository) {
    suspend operator fun invoke(id: String, kind: EinvoiceFileKind): AppResult<EinvoiceFile> =
        repository.downloadEinvoiceFile(id, kind)
}

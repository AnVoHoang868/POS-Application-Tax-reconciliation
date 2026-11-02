package com.pos.tax.reconciliation.domain.usecase.importreceipt

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptFilter
import com.pos.tax.reconciliation.domain.repository.ImportReceiptRepository
import javax.inject.Inject

class GetImportReceiptsUseCase @Inject constructor(private val repository: ImportReceiptRepository) {
    suspend operator fun invoke(filter: ImportReceiptFilter, cursor: String?): AppResult<PagedResult<ImportReceipt>> =
        repository.list(filter, cursor)
}

/** Tài khoản chi tiền khi lập phiếu nhập: không số dư (SEC-M9-09). */
class GetImportPaymentAccountsUseCase @javax.inject.Inject constructor(
    private val repository: com.pos.tax.reconciliation.domain.repository.ImportReceiptRepository
) {
    suspend operator fun invoke(): com.pos.tax.reconciliation.core.result.AppResult<List<com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption>> =
        repository.paymentAccounts()
}

package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayAccount
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPaymentResult
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.domain.model.supplierdebt.PayDebtParams
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtDetail
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtFilter

interface SupplierDebtRepository {
    suspend fun list(filter: SupplierDebtFilter, cursor: String?): AppResult<PagedResult<SupplierDebt>>
    suspend fun summary(): AppResult<DebtSummary>
    suspend fun paymentAccounts(): AppResult<List<DebtPayAccount>>
    suspend fun get(id: String): AppResult<SupplierDebtDetail>
    /** 201 hoặc 200 (gửi lại cùng id): cả hai đều trả đợt trả và khoản nợ sau cập nhật. */
    suspend fun pay(params: PayDebtParams): AppResult<DebtPaymentResult>
}

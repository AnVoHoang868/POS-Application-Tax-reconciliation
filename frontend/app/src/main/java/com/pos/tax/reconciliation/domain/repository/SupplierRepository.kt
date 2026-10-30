package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.supplier.CreateSupplierParams
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.domain.model.supplier.SupplierDetail
import com.pos.tax.reconciliation.domain.model.supplier.SupplierFilter
import com.pos.tax.reconciliation.domain.model.supplier.UpdateSupplierParams

interface SupplierRepository {
    suspend fun list(filter: SupplierFilter, cursor: String?): AppResult<PagedResult<Supplier>>
    suspend fun get(id: String): AppResult<SupplierDetail>
    suspend fun create(params: CreateSupplierParams): AppResult<Supplier>
    suspend fun update(id: String, params: UpdateSupplierParams): AppResult<Supplier>
    /** Xóa mềm: máy chủ từ chối khi còn nợ hoặc đã có phiếu nhập hoàn tất. */
    suspend fun delete(id: String): AppResult<Unit>
}

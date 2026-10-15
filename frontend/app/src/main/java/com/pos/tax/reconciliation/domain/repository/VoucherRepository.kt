package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherCheck
import com.pos.tax.reconciliation.domain.model.voucher.VoucherFilter
import com.pos.tax.reconciliation.domain.model.voucher.VoucherForm
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus

interface VoucherRepository {
    suspend fun list(filter: VoucherFilter, cursor: String?): AppResult<PagedResult<Voucher>>
    suspend fun get(id: String): AppResult<Voucher>
    suspend fun create(form: VoucherForm): AppResult<Voucher>
    suspend fun update(id: String, form: VoucherForm): AppResult<Voucher>
    /** Bật hoặc tắt voucher (ACTIVE/INACTIVE). */
    suspend fun setStatus(id: String, status: VoucherStatus): AppResult<Voucher>
    /** Xóa voucher chưa từng được dùng. */
    suspend fun delete(id: String): AppResult<Unit>
    suspend fun validate(code: String, orderAmount: Long, customerId: String?): AppResult<VoucherCheck>
}

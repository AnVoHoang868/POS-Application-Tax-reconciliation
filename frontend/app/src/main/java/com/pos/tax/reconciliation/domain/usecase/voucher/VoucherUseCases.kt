package com.pos.tax.reconciliation.domain.usecase.voucher

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.voucher.AvailableVoucher
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherCheck
import com.pos.tax.reconciliation.domain.model.voucher.VoucherFilter
import com.pos.tax.reconciliation.domain.model.voucher.VoucherForm
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import com.pos.tax.reconciliation.domain.repository.VoucherRepository
import javax.inject.Inject

class GetVouchersUseCase @Inject constructor(private val repository: VoucherRepository) {
    suspend operator fun invoke(filter: VoucherFilter, cursor: String?): AppResult<PagedResult<Voucher>> =
        repository.list(filter, cursor)
}

class GetVoucherUseCase @Inject constructor(private val repository: VoucherRepository) {
    suspend operator fun invoke(id: String): AppResult<Voucher> = repository.get(id)
}

class CreateVoucherUseCase @Inject constructor(private val repository: VoucherRepository) {
    suspend operator fun invoke(form: VoucherForm): AppResult<Voucher> = repository.create(form)
}

class UpdateVoucherUseCase @Inject constructor(private val repository: VoucherRepository) {
    suspend operator fun invoke(id: String, form: VoucherForm): AppResult<Voucher> = repository.update(id, form)
}

class SetVoucherStatusUseCase @Inject constructor(private val repository: VoucherRepository) {
    suspend operator fun invoke(id: String, status: VoucherStatus): AppResult<Voucher> =
        repository.setStatus(id, status)
}

class GetAvailableVouchersUseCase @Inject constructor(private val repository: VoucherRepository) {
    suspend operator fun invoke(orderAmount: Long, customerId: String?): AppResult<List<AvailableVoucher>> =
        repository.available(orderAmount, customerId)
}

class ValidateVoucherUseCase @Inject constructor(private val repository: VoucherRepository) {
    suspend operator fun invoke(code: String, orderAmount: Long, customerId: String?): AppResult<VoucherCheck> =
        repository.validate(code, orderAmount, customerId)
}

class DeleteVoucherUseCase @Inject constructor(private val repository: VoucherRepository) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.delete(id)
}

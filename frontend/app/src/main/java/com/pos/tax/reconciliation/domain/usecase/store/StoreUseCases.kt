package com.pos.tax.reconciliation.domain.usecase.store

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.store.Store
import com.pos.tax.reconciliation.domain.model.store.UpdateStoreParams
import com.pos.tax.reconciliation.domain.repository.StoreRepository
import javax.inject.Inject

class GetStoreUseCase @Inject constructor(private val repository: StoreRepository) {
    suspend operator fun invoke(): AppResult<Store> = repository.getStore()
}

class UpdateStoreUseCase @Inject constructor(private val repository: StoreRepository) {
    suspend operator fun invoke(params: UpdateStoreParams): AppResult<Store> = repository.updateStore(params)
}

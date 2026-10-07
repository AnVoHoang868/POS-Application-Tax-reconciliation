package com.pos.tax.reconciliation.domain.usecase.staff

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.staff.CreateStaffParams
import com.pos.tax.reconciliation.domain.model.staff.PermissionCatalog
import com.pos.tax.reconciliation.domain.model.staff.UpdateStaffParams
import com.pos.tax.reconciliation.domain.repository.StaffRepository
import javax.inject.Inject

class GetStaffUseCase @Inject constructor(private val repository: StaffRepository) {
    suspend operator fun invoke(): AppResult<List<UserProfile>> = repository.getStaff()
}

class GetPermissionCatalogUseCase @Inject constructor(private val repository: StaffRepository) {
    suspend operator fun invoke(): AppResult<PermissionCatalog> = repository.getPermissionCatalog()
}

class CreateStaffUseCase @Inject constructor(private val repository: StaffRepository) {
    suspend operator fun invoke(params: CreateStaffParams): AppResult<UserProfile> =
        repository.createStaff(params)
}

class UpdateStaffUseCase @Inject constructor(private val repository: StaffRepository) {
    suspend operator fun invoke(id: String, params: UpdateStaffParams): AppResult<UserProfile> =
        repository.updateStaff(id, params)
}

class SetStaffLockedUseCase @Inject constructor(private val repository: StaffRepository) {
    suspend operator fun invoke(id: String, locked: Boolean, reason: String? = null): AppResult<UserProfile> =
        repository.setLocked(id, locked, reason)
}

class ResetStaffPasswordUseCase @Inject constructor(private val repository: StaffRepository) {
    suspend operator fun invoke(id: String, newPassword: String): AppResult<UserProfile> =
        repository.resetPassword(id, newPassword)
}

class DeleteStaffUseCase @Inject constructor(private val repository: StaffRepository) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.deleteStaff(id)
}

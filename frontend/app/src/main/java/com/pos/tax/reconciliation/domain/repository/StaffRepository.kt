package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.staff.CreateStaffParams
import com.pos.tax.reconciliation.domain.model.staff.PermissionCatalog
import com.pos.tax.reconciliation.domain.model.staff.UpdateStaffParams

interface StaffRepository {
    suspend fun getStaff(): AppResult<List<UserProfile>>
    suspend fun getPermissionCatalog(): AppResult<PermissionCatalog>
    suspend fun createStaff(params: CreateStaffParams): AppResult<UserProfile>
    suspend fun updateStaff(id: String, params: UpdateStaffParams): AppResult<UserProfile>
    suspend fun setLocked(id: String, locked: Boolean, reason: String? = null): AppResult<UserProfile>
    suspend fun resetPassword(id: String, newPassword: String): AppResult<UserProfile>
    suspend fun deleteStaff(id: String): AppResult<Unit>
}

package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.network.safeApiCallUnit
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.UsersApiService
import com.pos.tax.reconciliation.data.remote.dto.auth.UserProfileDto
import com.pos.tax.reconciliation.data.remote.dto.auth.toDomain
import com.pos.tax.reconciliation.data.remote.dto.staff.CreateUserRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.LockRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.ResetPasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.UpdateUserRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.toDto
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.staff.CreateStaffParams
import com.pos.tax.reconciliation.domain.model.staff.PermissionCatalog
import com.pos.tax.reconciliation.domain.model.staff.UpdateStaffParams
import com.pos.tax.reconciliation.domain.repository.StaffRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StaffRepositoryImpl @Inject constructor(
    private val api: UsersApiService
) : StaffRepository {

    override suspend fun getStaff(): AppResult<List<UserProfile>> {
        val all = mutableListOf<UserProfileDto>()
        var cursor: String? = null
        do {
            when (val page = safeApiCall { api.listUsers(cursor = cursor) }) {
                is AppResult.Success -> {
                    all += page.data.items
                    cursor = page.data.nextCursor
                }
                is AppResult.Failure -> return page
                is AppResult.Loading -> return page
            }
        } while (cursor != null)
        return AppResult.Success(all.map { it.toDomain() })
    }

    override suspend fun getPermissionCatalog(): AppResult<PermissionCatalog> =
        safeApiCall { api.getPermissionCatalog() }.map { it.toDomain() }

    override suspend fun createStaff(params: CreateStaffParams): AppResult<UserProfile> {
        val dto = CreateUserRequestDto(
            fullName = params.fullName.trim(),
            email = params.email.trim().lowercase(),
            username = params.username.trim(),
            role = params.role.value,
            password = params.password,
            phone = params.phone?.trim()?.ifEmpty { null },
            permissions = params.permissions?.toDto()
        )
        return safeApiCall { api.createUser(dto) }.map { it.toDomain() }
    }

    override suspend fun updateStaff(id: String, params: UpdateStaffParams): AppResult<UserProfile> {
        val dto = UpdateUserRequestDto(
            fullName = params.fullName?.trim(),
            email = params.email?.trim()?.lowercase(),
            phone = params.phone?.trim(),
            role = params.role?.value,
            permissions = params.permissions?.toDto()
        )
        return safeApiCall { api.updateUser(id, dto) }.map { it.toDomain() }
    }

    override suspend fun setLocked(id: String, locked: Boolean, reason: String?): AppResult<UserProfile> {
        val body = LockRequestDto(reason = reason?.trim()?.ifEmpty { null })
        return if (locked) {
            safeApiCall { api.lockUser(id, body) }
        } else {
            safeApiCall { api.unlockUser(id, body) }
        }.map { it.toDomain() }
    }

    override suspend fun resetPassword(id: String, newPassword: String): AppResult<UserProfile> =
        safeApiCall { api.resetPassword(id, ResetPasswordRequestDto(newPassword)) }.map { it.toDomain() }

    override suspend fun deleteStaff(id: String): AppResult<Unit> =
        safeApiCallUnit { api.deleteUser(id) }
}

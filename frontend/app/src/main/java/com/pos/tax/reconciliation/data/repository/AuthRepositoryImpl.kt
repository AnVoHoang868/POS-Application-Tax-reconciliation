package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.remote.api.AuthApiService
import com.pos.tax.reconciliation.data.remote.dto.auth.ChangePasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.LoginRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.RegisterStoreRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.TokenResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.toDomain
import com.pos.tax.reconciliation.domain.model.auth.ChangePasswordParams
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.model.auth.RegisterStoreParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val apiService: AuthApiService,
    private val tokenManager: TokenManager,
    private val permissionChecker: PermissionChecker
) : AuthRepository {

    override suspend fun login(params: LoginParams): AppResult<UserSession> {
        val dto = LoginRequestDto(
            email = params.email.trim().lowercase(),
            password = params.password,
            deviceId = tokenManager.getDeviceId()
        )
        return persistSession(safeApiCall { apiService.login(dto) })
    }

    override suspend fun registerStore(params: RegisterStoreParams): AppResult<UserSession> {
        val dto = RegisterStoreRequestDto(
            storeName = params.storeName.trim(),
            adminName = params.adminName.trim(),
            email = params.email.trim().lowercase(),
            password = params.password,
            taxCode = params.taxCode?.trim()?.ifEmpty { null },
            phone = params.phone?.trim()?.ifEmpty { null },
            businessType = params.businessType?.trim()?.ifEmpty { null }
        )
        return persistSession(safeApiCall { apiService.registerStore(dto) })
    }

    override suspend fun changePassword(params: ChangePasswordParams): AppResult<UserSession> {
        val dto = ChangePasswordRequestDto(
            currentPassword = params.currentPassword,
            newPassword = params.newPassword
        )
        return persistSession(safeApiCall { apiService.changePassword(dto) })
    }

    override suspend fun getCurrentUserProfile(): AppResult<UserProfile> {
        return when (val result = safeApiCall { apiService.getCurrentUserProfile() }) {
            is AppResult.Success -> {
                val profile = result.data.user.toDomain()
                    .copy(permissions = result.data.permissions.toSet())
                permissionChecker.update(profile.permissions)
                AppResult.Success(profile)
            }
            is AppResult.Failure -> result
            is AppResult.Loading -> result
        }
    }

    override suspend fun logout() {
        tokenManager.clearSession()
        permissionChecker.clear()
    }

    /** Lưu phiên và cờ quyền sau khi máy chủ cấp token (đăng nhập, đăng ký, đổi mật khẩu). */
    private suspend fun persistSession(result: AppResult<TokenResponseDto>): AppResult<UserSession> {
        return when (result) {
            is AppResult.Success -> {
                val session = result.data.toDomain()
                tokenManager.saveSession(
                    accessToken = session.accessToken,
                    role = session.user.role.value,
                    storeId = session.user.storeId,
                    userId = session.user.id
                )
                permissionChecker.update(session.user.permissions)
                AppResult.Success(session, result.message)
            }
            is AppResult.Failure -> result
            is AppResult.Loading -> result
        }
    }
}

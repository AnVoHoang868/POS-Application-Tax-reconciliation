package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.remote.api.AuthApiService
import com.pos.tax.reconciliation.data.remote.dto.auth.*
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.*
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val apiService: AuthApiService,
    private val tokenManager: TokenManager
) : AuthRepository {

    override suspend fun login(params: LoginParams): AppResult<UserSession> {
        val dto = LoginRequestDto(
            usernameOrPhone = params.usernameOrPhone,
            password = params.password
        )
        val result = safeApiCall { apiService.login(dto) }
        return when (result) {
            is AppResult.Success -> {
                val session = result.data.toDomain()
                tokenManager.saveSession(
                    accessToken = session.accessToken,
                    refreshToken = "",
                    role = session.user.role.value,
                    storeId = session.user.storeId,
                    userId = session.user.id
                )
                AppResult.Success(session)
            }
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun publicRegister(params: PublicRegisterParams): AppResult<UserSession> {
        val dto = PublicRegisterRequestDto(
            fullName = params.fullName,
            username = params.username,
            password = params.password,
            phoneNumber = params.phoneNumber,
            email = params.email,
            storeName = params.storeName
        )
        val result = safeApiCall { apiService.publicRegister(dto) }
        return when (result) {
            is AppResult.Success -> {
                val session = result.data.toDomain()
                tokenManager.saveSession(
                    accessToken = session.accessToken,
                    refreshToken = "",
                    role = session.user.role.value,
                    storeId = session.user.storeId,
                    userId = session.user.id
                )
                AppResult.Success(session)
            }
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun registerStaff(params: RegisterStaffParams): AppResult<UserProfile> {
        val dto = RegisterStaffRequestDto(
            storeId = params.storeId,
            fullName = params.fullName,
            username = params.username,
            password = params.password,
            phoneNumber = params.phoneNumber,
            email = params.email,
            role = params.role.value
        )
        val result = safeApiCall { apiService.registerStaff(dto) }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.toDomain())
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun inviteStaff(params: InviteStaffParams): AppResult<InviteStaffResult> {
        val dto = InviteStaffRequestDto(
            fullName = params.fullName,
            username = params.username,
            phoneNumber = params.phoneNumber,
            email = params.email
        )
        val result = safeApiCall { apiService.inviteStaff(dto) }
        return when (result) {
            is AppResult.Success -> AppResult.Success(
                InviteStaffResult(
                    user = result.data.user.toDomain(),
                    temporaryPassword = result.data.temporaryPassword,
                    activationToken = result.data.activationToken
                )
            )
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun activateAccount(params: ActivateAccountParams): AppResult<UserSession> {
        val dto = ActivateAccountRequestDto(
            usernameOrPhone = params.usernameOrPhone,
            activationToken = params.activationToken,
            newPassword = params.newPassword
        )
        val result = safeApiCall { apiService.activateAccount(dto) }
        return when (result) {
            is AppResult.Success -> {
                val session = result.data.toDomain()
                tokenManager.saveSession(
                    accessToken = session.accessToken,
                    refreshToken = "",
                    role = session.user.role.value,
                    storeId = session.user.storeId,
                    userId = session.user.id
                )
                AppResult.Success(session)
            }
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun getCurrentUserProfile(): AppResult<UserProfile> {
        val result = safeApiCall { apiService.getCurrentUserProfile() }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.toDomain())
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun logout() {
        tokenManager.clearSession()
    }

    private fun TokenResponseDto.toDomain(): UserSession {
        return UserSession(
            accessToken = accessToken,
            tokenType = tokenType,
            user = user.toDomain()
        )
    }

    private fun UserProfileDto.toDomain(): UserProfile {
        return UserProfile(
            id = id,
            storeId = storeId,
            fullName = fullName,
            username = username,
            phoneNumber = phoneNumber,
            email = email,
            role = UserRole.fromString(role),
            status = status,
            avatar = avatar,
            lastLoginAt = lastLoginAt
        )
    }
}

package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.remote.api.AuthApiService
import com.pos.tax.reconciliation.data.remote.dto.auth.ChangePasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.ForgotPasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.ResetPasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.LoginRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.RegisterStoreRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.TokenResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.UpdateProfileRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.toDomain
import com.pos.tax.reconciliation.domain.model.auth.ChangePasswordParams
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.model.auth.RegisterStoreParams
import com.pos.tax.reconciliation.domain.model.auth.UpdateProfileParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val apiService: AuthApiService,
    private val tokenManager: TokenManager,
    private val permissionChecker: PermissionChecker,
    private val catalogRepository: com.pos.tax.reconciliation.domain.repository.CatalogRepository,
    private val warrantyLocalData: com.pos.tax.reconciliation.data.local.memory.WarrantyLocalData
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

    override suspend fun requestPasswordReset(email: String): AppResult<Unit> =
        safeApiCall { apiService.forgotPassword(ForgotPasswordRequestDto(email.trim().lowercase())) }.map { }

    override suspend fun resetPassword(email: String, code: String, newPassword: String): AppResult<Unit> =
        safeApiCall {
            apiService.resetPassword(ResetPasswordRequestDto(email.trim().lowercase(), code.trim(), newPassword))
        }.map { }

    override suspend fun getCurrentUserProfile(): AppResult<UserProfile> {
        return when (val result = safeApiCall { apiService.getCurrentUserProfile() }) {
            is AppResult.Success -> {
                val profile = result.data.user.toDomain().copy(
                    permissions = result.data.permissions.toSet(),
                    canViewBalances = result.data.canViewBalances,
                    canManageExpenseCategories = result.data.canManageExpenseCategories,
                    subscriptionReadOnly = result.data.subscription?.readOnly ?: false
                )
                permissionChecker.update(profile.permissions, profile.canViewBalances, profile.subscriptionReadOnly, profile.canManageExpenseCategories)
                AppResult.Success(profile)
            }
            is AppResult.Failure -> result
            is AppResult.Loading -> result
        }
    }

    override suspend fun updateProfile(params: UpdateProfileParams): AppResult<UserProfile> {
        val dto = UpdateProfileRequestDto(
            fullName = params.fullName.trim(),
            phone = params.phone.trim().replace(" ", ""),
            email = params.email?.trim()?.lowercase()?.ifEmpty { null },
            currentPassword = params.currentPassword?.ifEmpty { null }
        )
        return safeApiCall { apiService.updateProfile(dto) }.map { it.toDomain() }
    }

    override suspend fun uploadAvatar(file: File): AppResult<UserProfile> {
        val part = MultipartBody.Part.createFormData(
            name = "file",
            filename = file.name,
            body = file.asRequestBody("image/jpeg".toMediaType())
        )
        return safeApiCall { apiService.uploadAvatar(part) }.map { it.toDomain() }
    }

    override suspend fun logout() {
        tokenManager.clearSession()
        permissionChecker.clear()
        // Điện thoại có thể dùng chung: bỏ bộ đệm danh mục của cửa hàng cũ (AGENT_FRONTEND 5.2).
        catalogRepository.clear()
        // M6: bỏ dữ liệu khách/serial trong bộ nhớ và ảnh chia sẻ (dùng cả khi phiên bị thu hồi qua endSession).
        warrantyLocalData.clear()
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
                // /login không trả can_view_balances và can_manage_expense_categories: mặc định false tới khi /auth/me trả (SEC-M9-06).
                permissionChecker.update(session.user.permissions, canViewBalances = false, canManageExpenseCategories = false)
                AppResult.Success(session, result.message)
            }
            is AppResult.Failure -> result
            is AppResult.Loading -> result
        }
    }
}

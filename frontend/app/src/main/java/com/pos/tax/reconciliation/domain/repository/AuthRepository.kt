package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.ChangePasswordParams
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.model.auth.RegisterStoreParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession

interface AuthRepository {
    suspend fun login(params: LoginParams): AppResult<UserSession>
    suspend fun registerStore(params: RegisterStoreParams): AppResult<UserSession>
    /** Thành công trả về token mới (tăng tokenVersion); máy hiện tại không bị đăng xuất. */
    suspend fun changePassword(params: ChangePasswordParams): AppResult<UserSession>
    suspend fun getCurrentUserProfile(): AppResult<UserProfile>
    suspend fun logout()
}

package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.*

interface AuthRepository {
    suspend fun login(params: LoginParams): AppResult<UserSession>
    suspend fun publicRegister(params: PublicRegisterParams): AppResult<UserSession>
    suspend fun registerStaff(params: RegisterStaffParams): AppResult<UserProfile>
    suspend fun inviteStaff(params: InviteStaffParams): AppResult<InviteStaffResult>
    suspend fun activateAccount(params: ActivateAccountParams): AppResult<UserSession>
    suspend fun getCurrentUserProfile(): AppResult<UserProfile>
    suspend fun logout()
}

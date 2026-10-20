package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import java.io.File
import javax.inject.Inject

class UploadAvatarUseCase @Inject constructor(
    private val repository: AuthRepository
) {
    suspend operator fun invoke(file: File): AppResult<UserProfile> {
        return repository.uploadAvatar(file)
    }
}

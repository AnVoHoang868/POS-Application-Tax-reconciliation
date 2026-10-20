package com.pos.tax.reconciliation.data.remote.dto.auth

import com.pos.tax.reconciliation.core.network.resolveMediaUrl
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession

fun UserProfileDto.toDomain(): UserProfile = UserProfile(
    id = id,
    storeId = storeId,
    fullName = fullName,
    username = username,
    phoneNumber = phoneNumber,
    email = email,
    role = UserRole.fromString(role),
    status = status,
    avatar = resolveMediaUrl(avatar),
    lastLoginAt = lastLoginAt,
    permissions = permissions.toSet(),
    mustChangePassword = mustChangePassword
)

fun TokenResponseDto.toDomain(): UserSession = UserSession(
    accessToken = accessToken,
    tokenType = tokenType,
    user = user.toDomain().copy(mustChangePassword = mustChangePassword || user.mustChangePassword)
)

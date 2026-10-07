package com.pos.tax.reconciliation.data.remote.dto.staff

import com.pos.tax.reconciliation.domain.model.staff.PermissionCatalog
import com.pos.tax.reconciliation.domain.model.staff.PermissionOverrides
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class PermissionOverridesDto(
    @Json(name = "grant") val grant: List<String> = emptyList(),
    @Json(name = "revoke") val revoke: List<String> = emptyList()
)

fun PermissionOverrides.toDto() = PermissionOverridesDto(grant = grant.sorted(), revoke = revoke.sorted())

@JsonClass(generateAdapter = true)
data class CreateUserRequestDto(
    @Json(name = "full_name") val fullName: String,
    @Json(name = "email") val email: String,
    @Json(name = "username") val username: String,
    @Json(name = "role") val role: String,
    @Json(name = "password") val password: String,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "permissions") val permissions: PermissionOverridesDto? = null
)

/** PATCH: trường null không được gửi (Moshi bỏ qua null) nên máy chủ giữ nguyên giá trị cũ. */
@JsonClass(generateAdapter = true)
data class UpdateUserRequestDto(
    @Json(name = "full_name") val fullName: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "role") val role: String? = null,
    @Json(name = "permissions") val permissions: PermissionOverridesDto? = null
)

@JsonClass(generateAdapter = true)
data class LockRequestDto(
    @Json(name = "reason") val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class ResetPasswordRequestDto(
    @Json(name = "new_password") val newPassword: String
)

@JsonClass(generateAdapter = true)
data class PermissionCatalogDto(
    @Json(name = "flags") val flags: List<String> = emptyList(),
    @Json(name = "admin_only") val adminOnly: List<String> = emptyList(),
    @Json(name = "role_defaults") val roleDefaults: Map<String, List<String>> = emptyMap()
) {
    fun toDomain() = PermissionCatalog(
        flags = flags,
        adminOnly = adminOnly.toSet(),
        roleDefaults = roleDefaults.mapValues { it.value.toSet() }
    )
}

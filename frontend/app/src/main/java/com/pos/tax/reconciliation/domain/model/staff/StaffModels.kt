package com.pos.tax.reconciliation.domain.model.staff

import com.pos.tax.reconciliation.domain.model.UserRole

/** Cờ quyền cấp thêm / thu hồi so với bộ cờ mặc định của vai trò. */
data class PermissionOverrides(
    val grant: Set<String> = emptySet(),
    val revoke: Set<String> = emptySet()
)

data class PermissionCatalog(
    val flags: List<String>,
    val adminOnly: Set<String>,
    val roleDefaults: Map<String, Set<String>>
) {
    fun defaultsFor(role: UserRole): Set<String> = roleDefaults[role.value].orEmpty()

    /** Cờ có thể bật/tắt từng người (không gồm cờ chỉ dành cho ADMIN). */
    val delegableFlags: List<String> get() = flags.filterNot { it in adminOnly }

    /** Từ tập cờ muốn có suy ra phần cấp thêm / thu hồi so với mặc định vai trò. */
    fun overridesFor(role: UserRole, desired: Set<String>): PermissionOverrides {
        val base = defaultsFor(role)
        return PermissionOverrides(
            grant = (desired - base).filterNot { it in adminOnly }.toSet(),
            revoke = (base - desired)
        )
    }
}

data class CreateStaffParams(
    val fullName: String,
    val email: String,
    val username: String,
    val role: UserRole,
    val password: String,
    val phone: String? = null,
    val permissions: PermissionOverrides? = null
)

data class UpdateStaffParams(
    val fullName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val role: UserRole? = null,
    val permissions: PermissionOverrides? = null
)

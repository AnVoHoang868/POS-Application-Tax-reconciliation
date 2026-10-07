package com.pos.tax.reconciliation.data.remote.dto.staff

import com.pos.tax.reconciliation.domain.model.staff.PermissionOverrides
import org.junit.Assert.assertEquals
import org.junit.Test

class StaffDtosMappingTest {

    @Test
    fun `PermissionOverrides toDto sorts grant and revoke lists`() {
        val domain = PermissionOverrides(
            grant = setOf("sale.create", "price.override"),
            revoke = setOf("report.view", "customer.manage")
        )

        val dto = domain.toDto()

        assertEquals(listOf("price.override", "sale.create"), dto.grant)
        assertEquals(listOf("customer.manage", "report.view"), dto.revoke)
    }

    @Test
    fun `PermissionCatalogDto maps to domain PermissionCatalog`() {
        val dto = PermissionCatalogDto(
            flags = listOf("sale.create", "user.manage"),
            adminOnly = listOf("user.manage"),
            roleDefaults = mapOf(
                "STAFF" to listOf("sale.create"),
                "MANAGER" to listOf("sale.create", "price.override")
            )
        )

        val domain = dto.toDomain()

        assertEquals(listOf("sale.create", "user.manage"), domain.flags)
        assertEquals(setOf("user.manage"), domain.adminOnly)
        assertEquals(setOf("sale.create"), domain.roleDefaults["STAFF"])
        assertEquals(setOf("sale.create", "price.override"), domain.roleDefaults["MANAGER"])
    }
}

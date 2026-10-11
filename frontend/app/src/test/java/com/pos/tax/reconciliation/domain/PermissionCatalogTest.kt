package com.pos.tax.reconciliation.domain

import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.staff.PermissionCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionCatalogTest {

    private val catalog = PermissionCatalog(
        flags = listOf("sale.create", "price.override", "product.write", "user.manage", "account.manage"),
        adminOnly = setOf("user.manage", "account.manage"),
        roleDefaults = mapOf(
            "STAFF" to setOf("sale.create"),
            "MANAGER" to setOf("sale.create", "price.override", "product.write")
        )
    )

    @Test
    fun `khong co thay doi thi khong cap them khong thu hoi`() {
        val o = catalog.overridesFor(UserRole.STAFF, setOf("sale.create"))
        assertTrue(o.grant.isEmpty() && o.revoke.isEmpty())
    }

    @Test
    fun `bat them quyen thi vao grant, tat quyen mac dinh thi vao revoke`() {
        val o = catalog.overridesFor(UserRole.MANAGER, setOf("sale.create", "price.override"))
        assertTrue(o.grant.isEmpty())
        assertEquals(setOf("product.write"), o.revoke)

        val g = catalog.overridesFor(UserRole.STAFF, setOf("sale.create", "price.override"))
        assertEquals(setOf("price.override"), g.grant)
    }

    @Test
    fun `co chi danh cho ADMIN khong bao gio duoc cap`() {
        val o = catalog.overridesFor(UserRole.STAFF, setOf("sale.create", "user.manage"))
        assertTrue(o.grant.isEmpty())
    }

    @Test
    fun `chi liet ke co co the uy quyen`() {
        assertEquals(listOf("sale.create", "price.override", "product.write"), catalog.delegableFlags)
    }
}

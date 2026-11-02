package com.pos.tax.reconciliation.core.security

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PermissionBindToTest {

    private data class S(val can: Boolean = false)

    @Test
    fun `chua loaded thi giu nguyen, loaded roi thi cap nhat va theo doi thay doi`() = runTest {
        val checker = PermissionChecker()
        val state = MutableStateFlow(S())
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        checker.bindTo(scope, state) { copy(can = checker.has(Permissions.STOCK_COUNT)) }
        assertEquals(S(false), state.value)
        checker.update(listOf(Permissions.STOCK_COUNT))
        assertEquals(S(true), state.value)
        checker.update(emptyList())
        assertEquals(S(false), state.value)
    }

    @Test
    fun `update dat loaded sau cung nen nguoi quan sat thay du co phu`() {
        val checker = PermissionChecker()
        checker.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = true, canManageExpenseCategories = true)
        assertEquals(true, checker.loaded.value && checker.canViewCashbookReport() && checker.canManageCategories())
    }
}

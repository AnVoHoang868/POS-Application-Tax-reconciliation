package com.pos.tax.reconciliation.ui.feature.tax.books.list

import app.cash.turbine.test
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TaxBookListViewModelTest {

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `danh muc tinh chi co S1A va S2A kem mau`() {
        val v = TaxBookListViewModel(taxChecker(view = true), fakeClock())
        assertEquals(listOf("S1A", "S2A"), v.uiState.value.entries.map { it.code })
        assertEquals(listOf("S1a-HKD", "S2a-HKD"), v.uiState.value.entries.map { it.formRef })
        assertEquals(2026, v.uiState.value.year)
    }

    @Test
    fun `chu so huu quyen xem moi mo duoc sach`() = runTest {
        val v = TaxBookListViewModel(taxChecker(view = true), fakeClock())
        v.uiEffect.test {
            v.onEvent(TaxBookListUiEvent.OnOpenBook("S2A"))
            assertEquals(TaxBookListUiEffect.NavigateToBook("S2A"), awaitItem())
            v.onEvent(TaxBookListUiEvent.OnOpenBook("S2B"))      // hidden books are not in the catalog
            expectNoEvents()
        }
    }

    @Test
    fun `mat mang hang mo di khong mo duoc, khong quyen thi noPermission`() = runTest {
        val v = TaxBookListViewModel(taxChecker(view = true), fakeClock())
        v.onEvent(TaxBookListUiEvent.OnConnectivityChanged(false))
        v.uiEffect.test {
            v.onEvent(TaxBookListUiEvent.OnOpenBook("S1A"))
            expectNoEvents()
        }
        assertTrue(TaxBookListViewModel(taxChecker(), fakeClock()).uiState.value.noPermission)
    }
}

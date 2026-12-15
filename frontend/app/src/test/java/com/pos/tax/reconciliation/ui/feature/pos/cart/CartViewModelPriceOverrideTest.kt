package com.pos.tax.reconciliation.ui.feature.pos.cart

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.pos.CartOps
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.domain.usecase.pos.FindCatalogByBarcodeUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetStockLevelsUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.SyncCatalogUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetLoyaltyConfigUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.ValidateVoucherUseCase
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** UI-OBS-01 (QA M5): người có price.override đổi được giá bán của dòng hàng trong giỏ; người không có thì không. */
@OptIn(ExperimentalCoroutinesApi::class)
class CartViewModelPriceOverrideTest {

    private val store = PosCartStore()
    private val tokenManager = mockk<TokenManager>()
    private val findByBarcode = mockk<FindCatalogByBarcodeUseCase>(relaxed = true)
    private val validateVoucher = mockk<ValidateVoucherUseCase>(relaxed = true)
    private val getLoyaltyConfig = mockk<GetLoyaltyConfigUseCase>()
    private val syncCatalog = mockk<SyncCatalogUseCase>()
    private val getStockLevels = mockk<GetStockLevelsUseCase>()

    private val product = CatalogProduct(
        id = "p1", sku = "SKU-1", barcode = null, name = "Chuột", unit = "cái", productType = ProductType.GOODS,
        sellingPrice = 10_000, trackWarranty = false, warrantyDays = 0, trackExpiry = false, imageUrl = null
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { tokenManager.getUserId() } returns "u1"
        coEvery { getLoyaltyConfig() } returns AppResult.Success(LoyaltyConfig.Disabled)
        coEvery { syncCatalog(any()) } returns AppResult.Success(Unit)
        coEvery { getStockLevels(any()) } returns AppResult.Success(emptyMap())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** uiState dùng WhileSubscribed: phải có người thu thập thì .value mới cập nhật. */
    private fun TestScope.vm(vararg flags: String): CartViewModel {
        val checker = PermissionChecker()
        checker.update(flags.toList())
        val viewModel = CartViewModel(
            store, checker, tokenManager, findByBarcode, validateVoucher, getLoyaltyConfig, syncCatalog, getStockLevels
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }

    private fun CartViewModel.withLine(): String {
        onEvent(CartUiEvent.OnProductPicked(product))
        return uiState.value.items.single().lineId
    }

    @Test
    fun `nguoi co price override thay nut doi gia`() = runTest {
        assertTrue(vm(Permissions.PRICE_OVERRIDE).uiState.value.canOverridePrice)
        assertFalse(vm().uiState.value.canOverridePrice)
        assertFalse(vm(Permissions.DISCOUNT_MANUAL).uiState.value.canOverridePrice)
    }

    @Test
    fun `doi gia mo hop thoai roi cap nhat dong va tam tinh`() = runTest {
        val vm = vm(Permissions.PRICE_OVERRIDE)
        val lineId = vm.withLine()
        vm.onEvent(CartUiEvent.OnQuantityChanged(lineId, 2.0))

        vm.onEvent(CartUiEvent.OnPriceOverrideClick(lineId))
        assertEquals(CartSheet.PriceOverride(lineId), vm.uiState.value.sheet)

        vm.onEvent(CartUiEvent.OnPriceOverrideSet(lineId, 8_000, "  khách quen  "))
        val item = vm.uiState.value.items.single()
        assertEquals(CartSheet.None, vm.uiState.value.sheet)
        assertEquals(8_000L, item.unitPrice)
        assertEquals("khách quen", item.priceOverride?.reason)
        assertEquals(16_000L, item.estimatedAmount)
        assertEquals(16_000L, vm.uiState.value.estimate.total)
    }

    @Test
    fun `gia 0 dong hop le`() = runTest {
        val vm = vm(Permissions.PRICE_OVERRIDE)
        val lineId = vm.withLine()
        vm.onEvent(CartUiEvent.OnPriceOverrideSet(lineId, 0, "tặng kèm"))
        assertEquals(0L, vm.uiState.value.items.single().unitPrice)
    }

    @Test
    fun `ve gia goc bo override`() = runTest {
        val vm = vm(Permissions.PRICE_OVERRIDE)
        val lineId = vm.withLine()
        vm.onEvent(CartUiEvent.OnPriceOverrideSet(lineId, 8_000, "khách quen"))
        vm.onEvent(CartUiEvent.OnPriceOverrideClear(lineId))
        val item = vm.uiState.value.items.single()
        assertNull(item.priceOverride)
        assertEquals(10_000L, item.unitPrice)
    }

    @Test
    fun `khong co quyen thi bo qua moi su kien doi gia`() = runTest {
        val vm = vm(Permissions.DISCOUNT_MANUAL)
        val lineId = vm.withLine()
        vm.onEvent(CartUiEvent.OnPriceOverrideClick(lineId))
        assertEquals(CartSheet.None, vm.uiState.value.sheet)
        vm.onEvent(CartUiEvent.OnPriceOverrideSet(lineId, 1, "gian lận"))
        assertNull(vm.uiState.value.items.single().priceOverride)
        assertEquals(10_000L, vm.uiState.value.items.single().unitPrice)
    }

    @Test
    fun `them lai san pham da doi gia tao dong moi thay vi cong don vao dong da doi gia`() = runTest {
        val vm = vm(Permissions.PRICE_OVERRIDE)
        val lineId = vm.withLine()
        vm.onEvent(CartUiEvent.OnPriceOverrideSet(lineId, 8_000, "khách quen"))
        vm.onEvent(CartUiEvent.OnProductPicked(product))
        val items = vm.uiState.value.items
        assertEquals(2, items.size)
        assertEquals(setOf(8_000L, 10_000L), items.map { it.unitPrice }.toSet())
        assertEquals(1, items.count { it.priceOverride == null })
        // CartOps giữ đúng quy tắc: chỉ gộp vào dòng chưa đổi giá
        assertEquals(1, CartOps.addProduct(emptyList(), product, 1.0) { "x" }.size)
    }
}

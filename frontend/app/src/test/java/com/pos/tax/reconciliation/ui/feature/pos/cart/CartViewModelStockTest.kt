package com.pos.tax.reconciliation.ui.feature.pos.cart

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** Nhận xét kiểm thử 2026-12-15: thu ngân phải biết hết hàng khi quét/chọn và trước màn thanh toán, không phải lúc tạo đơn. */
@OptIn(ExperimentalCoroutinesApi::class)
class CartViewModelStockTest {

    private val store = PosCartStore()
    private val tokenManager = mockk<TokenManager>()
    private val findByBarcode = mockk<FindCatalogByBarcodeUseCase>()
    private val validateVoucher = mockk<ValidateVoucherUseCase>(relaxed = true)
    private val getLoyaltyConfig = mockk<GetLoyaltyConfigUseCase>()
    private val syncCatalog = mockk<SyncCatalogUseCase>()
    private val getStockLevels = mockk<GetStockLevelsUseCase>()

    private val milk = CatalogProduct(
        id = "milk", sku = "SKU-1", barcode = "893", name = "Sữa", unit = "hộp", productType = ProductType.GOODS,
        sellingPrice = 10_000, trackWarranty = false, warrantyDays = 0, trackExpiry = false, imageUrl = null
    )

    private fun stock(sellable: String?) = AppResult.Success(mapOf("milk" to StockLevel("milk", sellable?.let(::BigDecimal))))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { tokenManager.getUserId() } returns "u1"
        coEvery { getLoyaltyConfig() } returns AppResult.Success(LoyaltyConfig.Disabled)
        coEvery { syncCatalog(any()) } returns AppResult.Success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.vm(): CartViewModel {
        val viewModel = CartViewModel(
            store, PermissionChecker(), tokenManager, findByBarcode, validateVoucher, getLoyaltyConfig, syncCatalog, getStockLevels
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }

    @Test
    fun `scanning a sold out product does not add it and says so`() = runTest {
        coEvery { findByBarcode("893") } returns AppResult.Success(milk)
        coEvery { getStockLevels(listOf("milk")) } returns stock("0.000")
        val vm = vm()

        vm.onEvent(CartUiEvent.OnBarcodeScanned("893"))

        assertTrue(vm.uiState.value.items.isEmpty())
        val effect = vm.uiEffect.first() as CartUiEffect.ShowShortages
        assertEquals("milk", effect.shortages.single().product.id)
    }

    @Test
    fun `picking with a known stock adds without asking the server, then the extra unit is refused`() = runTest {
        val vm = vm()
        val one = StockLevel("milk", BigDecimal("1.000"))

        vm.onEvent(CartUiEvent.OnProductPicked(milk, one))
        assertEquals(1, vm.uiState.value.items.size)

        vm.onEvent(CartUiEvent.OnProductPicked(milk, one))
        assertEquals(1.0, vm.uiState.value.items.single().quantity, 0.0)
        assertTrue(vm.uiEffect.first() is CartUiEffect.ShowShortages)
    }

    @Test
    fun `checkout asks the stock again and stays on the cart when a line is short`() = runTest {
        coEvery { getStockLevels(listOf("milk")) } returns stock("5.000") andThen stock("1.000")
        val vm = vm()
        vm.onEvent(CartUiEvent.OnProductPicked(milk))
        vm.onEvent(CartUiEvent.OnQuantityChanged(vm.uiState.value.items.single().lineId, 2.0))

        vm.onEvent(CartUiEvent.OnCheckoutClick)

        assertTrue(vm.uiEffect.first() is CartUiEffect.ShowShortages)
        assertEquals(setOf("milk"), vm.uiState.value.shortages.keys)
        assertTrue(!vm.uiState.value.isCheckingStock)
    }

    @Test
    fun `checkout goes on when the stock is enough or cannot be read`() = runTest {
        coEvery { getStockLevels(listOf("milk")) } returns stock(null) andThen AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(CartUiEvent.OnProductPicked(milk))

        vm.onEvent(CartUiEvent.OnCheckoutClick)

        assertEquals(CartUiEffect.NavigateToCheckout, vm.uiEffect.first())
    }
}

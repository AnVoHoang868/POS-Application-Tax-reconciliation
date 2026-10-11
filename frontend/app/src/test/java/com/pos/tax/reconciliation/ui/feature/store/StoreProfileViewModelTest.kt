package com.pos.tax.reconciliation.ui.feature.store

import android.content.Context
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.store.Store
import com.pos.tax.reconciliation.domain.model.store.UpdateStoreParams
import com.pos.tax.reconciliation.domain.usecase.store.GetStoreUseCase
import com.pos.tax.reconciliation.domain.usecase.store.UpdateStoreUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Phủ các case Thông tin cửa hàng (SP-xx). */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreProfileViewModelTest {

    private val context = mockk<Context>()
    private val getStore = mockk<GetStoreUseCase>()
    private val updateStore = mockk<UpdateStoreUseCase>()

    private val store = Store(
        id = "s1", name = "Tạp hóa An", taxCode = "0312345678", businessType = "RETAIL",
        taxFilingPeriod = "QUARTER", phone = "0901234567", email = "an@shop.vn", address = "1 Nguyễn Huệ"
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "msg"
        coEvery { getStore() } returns AppResult.Success(store)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(canEdit: Boolean = true): StoreProfileViewModel {
        val checker = PermissionChecker()
        if (canEdit) checker.update(listOf(Permissions.USER_MANAGE))
        return StoreProfileViewModel(context, checker, getStore, updateStore)
    }

    @Test
    fun `tai du lieu dien day du cac truong`() = runTest {
        val s = vm().uiState.value
        assertFalse(s.isLoading)
        assertEquals("Tạp hóa An", s.name)
        assertEquals("0312345678", s.taxCode)
        assertEquals("RETAIL", s.businessType)
        assertEquals("QUARTER", s.taxFilingPeriod)
        assertEquals("0901234567", s.phone)
        assertEquals("an@shop.vn", s.email)
        assertEquals("1 Nguyễn Huệ", s.address)
    }

    @Test
    fun `truong null tren may chu hien thanh chuoi rong`() = runTest {
        coEvery { getStore() } returns AppResult.Success(
            store.copy(taxCode = null, businessType = null, phone = null, email = null, address = null)
        )
        val s = vm().uiState.value
        assertEquals("", s.taxCode)
        assertEquals("", s.phone)
        assertEquals("", s.address)
    }

    @Test
    fun `chi nguoi co quyen user manage moi sua duoc`() = runTest {
        assertTrue(vm(canEdit = true).uiState.value.canEdit)
        assertFalse(vm(canEdit = false).uiState.value.canEdit)
    }

    @Test
    fun `nhan vien khong co quyen bam luu khong goi may chu`() = runTest {
        val v = vm(canEdit = false)
        v.onEvent(StoreProfileUiEvent.OnNameChanged("Ten moi"))
        v.onEvent(StoreProfileUiEvent.OnSave)
        coVerify(exactly = 0) { updateStore(any()) }
    }

    @Test
    fun `tai that bai hien loi va thu lai thanh cong`() = runTest {
        coEvery { getStore() } returns AppResult.Failure(AppError.Network("mat mang"))
        val v = vm()
        assertEquals("mat mang", v.uiState.value.loadError)
        assertFalse(v.uiState.value.isLoading)

        coEvery { getStore() } returns AppResult.Success(store)
        v.onEvent(StoreProfileUiEvent.OnRetry)
        assertNull(v.uiState.value.loadError)
        assertEquals("Tạp hóa An", v.uiState.value.name)
    }

    @Test
    fun `ten duoi 2 ky tu bi chan`() = runTest {
        val v = vm()
        v.onEvent(StoreProfileUiEvent.OnNameChanged(" A "))
        v.onEvent(StoreProfileUiEvent.OnSave)
        assertNotNull(v.uiState.value.nameError)
        coVerify(exactly = 0) { updateStore(any()) }
    }

    @Test
    fun `so dien thoai va email sai dinh dang bi chan`() = runTest {
        val v = vm()
        v.onEvent(StoreProfileUiEvent.OnPhoneChanged("12345"))
        v.onEvent(StoreProfileUiEvent.OnEmailChanged("abc@"))
        v.onEvent(StoreProfileUiEvent.OnSave)
        assertNotNull(v.uiState.value.phoneError)
        assertNotNull(v.uiState.value.emailError)
        coVerify(exactly = 0) { updateStore(any()) }
    }

    @Test
    fun `so dien thoai hop le o ca hai dang va cho phep de trong`() = runTest {
        coEvery { updateStore(any()) } returns AppResult.Success(store)
        val v = vm()
        for (phone in listOf("0901234567", "+84901234567", "")) {
            v.onEvent(StoreProfileUiEvent.OnPhoneChanged(phone))
            v.onEvent(StoreProfileUiEvent.OnSave)
            assertNull(phone, v.uiState.value.phoneError)
        }
        coVerify(exactly = 3) { updateStore(any()) }
    }

    @Test
    fun `sua truong thi xoa loi cua truong do`() = runTest {
        val v = vm()
        v.onEvent(StoreProfileUiEvent.OnNameChanged("A"))
        v.onEvent(StoreProfileUiEvent.OnSave)
        assertNotNull(v.uiState.value.nameError)
        v.onEvent(StoreProfileUiEvent.OnNameChanged("An"))
        assertNull(v.uiState.value.nameError)
    }

    @Test
    fun `luu thanh cong gui chuoi da cat khoang trang doi ky ke khai va hien toast`() = runTest {
        coEvery { updateStore(any()) } returns AppResult.Success(store.copy(name = "Tạp hóa Lan", taxFilingPeriod = "MONTH"))
        val v = vm()
        v.onEvent(StoreProfileUiEvent.OnNameChanged("  Tạp hóa Lan  "))
        v.onEvent(StoreProfileUiEvent.OnFilingPeriodChanged("MONTH"))
        v.onEvent(StoreProfileUiEvent.OnAddressChanged("  2 Lê Lợi "))
        v.uiEffect.test {
            v.onEvent(StoreProfileUiEvent.OnSave)
            assertEquals(StoreProfileUiEffect.ShowToast("msg"), awaitItem())
        }
        coVerify {
            updateStore(
                UpdateStoreParams(
                    name = "Tạp hóa Lan", taxCode = "0312345678", businessType = "RETAIL",
                    taxFilingPeriod = "MONTH", phone = "0901234567", email = "an@shop.vn", address = "2 Lê Lợi"
                )
            )
        }
        assertEquals("MONTH", v.uiState.value.taxFilingPeriod)
        assertFalse(v.uiState.value.isSaving)
    }

    @Test
    fun `luu that bai hien thong bao tu may chu va giu du lieu dang nhap`() = runTest {
        coEvery { updateStore(any()) } returns AppResult.Failure(
            AppError.Api(403, "PERMISSION_DENIED", "Không có quyền")
        )
        val v = vm()
        v.onEvent(StoreProfileUiEvent.OnNameChanged("Ten moi"))
        v.uiEffect.test {
            v.onEvent(StoreProfileUiEvent.OnSave)
            assertEquals(StoreProfileUiEffect.ShowToast("Không có quyền"), awaitItem())
        }
        assertEquals("Ten moi", v.uiState.value.name)
        assertFalse(v.uiState.value.isSaving)
    }
}

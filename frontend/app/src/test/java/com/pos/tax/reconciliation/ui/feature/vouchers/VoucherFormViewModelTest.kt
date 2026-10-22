package com.pos.tax.reconciliation.ui.feature.vouchers

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.domain.model.voucher.VoucherForm
import com.pos.tax.reconciliation.domain.usecase.voucher.CreateVoucherUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.DeleteVoucherUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.GetVoucherUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.UpdateVoucherUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
class VoucherFormViewModelTest {

    private val getVoucher = mockk<GetVoucherUseCase>()
    private val createVoucher = mockk<CreateVoucherUseCase>()
    private val updateVoucher = mockk<UpdateVoucherUseCase>()
    private val deleteVoucher = mockk<DeleteVoucherUseCase>(relaxed = true)

    // 2026-10-01 và 2026-12-31 dưới dạng mốc ngày của DatePicker (00:00 UTC).
    private val oct1 = 1_790_812_800_000L
    private val dec31 = 1_798_675_200_000L

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(editingId: String? = null, write: Boolean = true): VoucherFormViewModel {
        val checker = PermissionChecker()
        if (write) checker.update(listOf(Permissions.DISCOUNT_MANUAL))
        val handle = SavedStateHandle(editingId?.let { mapOf(ARG_VOUCHER_ID to it) } ?: emptyMap())
        return VoucherFormViewModel(handle, checker, getVoucher, createVoucher, updateVoucher, deleteVoucher)
    }

    private fun VoucherFormViewModel.fillValid() {
        onEvent(VoucherFormUiEvent.OnCodeChanged("sale10"))
        onEvent(VoucherFormUiEvent.OnValueChanged("10"))
        onEvent(VoucherFormUiEvent.OnStartDateChanged(oct1))
        onEvent(VoucherFormUiEvent.OnEndDateChanged(dec31))
    }

    @Test
    fun `ma tu viet hoa va bo ky tu khong hop le`() {
        val vm = vm()
        vm.onEvent(VoucherFormUiEvent.OnCodeChanged("sale 10!"))
        assertEquals("SALE10", vm.uiState.value.code)
    }

    @Test
    fun `nut luu tat cho den khi form hop le`() {
        val vm = vm()
        assertFalse(vm.uiState.value.canSubmit)
        vm.fillValid()
        assertTrue(vm.uiState.value.canSubmit)
    }

    @Test
    fun `khong co quyen discount manual thi khong luu duoc`() {
        val vm = vm(write = false)
        vm.fillValid()
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(VoucherFormUiEvent.OnSubmit)
        coVerify(exactly = 0) { createVoucher(any()) }
    }

    @Test
    fun `phan tram qua 100 bao loi duoi o`() {
        val vm = vm()
        vm.onEvent(VoucherFormUiEvent.OnValueChanged("150"))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_percent_range), vm.uiState.value.errors.value)
        vm.onEvent(VoucherFormUiEvent.OnValueChanged("15"))
        assertNull(vm.uiState.value.errors.value)
    }

    @Test
    fun `doi sang so tien co dinh thi bo tran giam va kiem tra lai gia tri`() {
        val vm = vm()
        vm.onEvent(VoucherFormUiEvent.OnValueChanged("50"))
        vm.onEvent(VoucherFormUiEvent.OnMaxDiscountChanged("20000"))
        vm.onEvent(VoucherFormUiEvent.OnTypeChanged(DiscountType.FIXED_AMOUNT))
        assertEquals("", vm.uiState.value.maxDiscount)
        assertNull(vm.uiState.value.errors.value)
        vm.onEvent(VoucherFormUiEvent.OnValueChanged("0"))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_value_min), vm.uiState.value.errors.value)
    }

    @Test
    fun `ngay ket thuc truoc ngay bat dau bao loi`() {
        val vm = vm()
        vm.onEvent(VoucherFormUiEvent.OnStartDateChanged(dec31))
        vm.onEvent(VoucherFormUiEvent.OnEndDateChanged(oct1))
        assertEquals(FieldError.Res(R.string.m4_voucher_error_date_order), vm.uiState.value.errors.endDate)
        // Dời ngày bắt đầu về trước thì lỗi ở ngày kết thúc biến mất.
        vm.onEvent(VoucherFormUiEvent.OnStartDateChanged(oct1))
        assertNull(vm.uiState.value.errors.endDate)
    }

    @Test
    fun `tao moi gui form dung va phat Saved`() = runTest {
        val form = slot<VoucherForm>()
        coEvery { createVoucher(capture(form)) } returns AppResult.Success(sampleVoucher("new"))
        val vm = vm()
        vm.fillValid()
        vm.onEvent(VoucherFormUiEvent.OnMinOrderChanged("100000"))
        vm.uiEffect.test {
            vm.onEvent(VoucherFormUiEvent.OnSubmit)
            assertEquals(VoucherFormUiEffect.Saved, awaitItem())
        }
        assertEquals("SALE10", form.captured.code)
        assertEquals(10L, form.captured.discountValue)
        assertEquals(100_000L, form.captured.minOrderAmount)
        assertNull(form.captured.usageLimit)
        assertNull(form.captured.maxDiscountAmount)
        assertTrue(form.captured.endDate > form.captured.startDate)
    }

    @Test
    fun `so tien co dinh khong gui tran giam`() = runTest {
        val form = slot<VoucherForm>()
        coEvery { createVoucher(capture(form)) } returns AppResult.Success(sampleVoucher("new"))
        val vm = vm()
        vm.fillValid()
        vm.onEvent(VoucherFormUiEvent.OnMaxDiscountChanged("20000"))
        vm.onEvent(VoucherFormUiEvent.OnTypeChanged(DiscountType.FIXED_AMOUNT))
        vm.onEvent(VoucherFormUiEvent.OnSubmit)
        assertNull(form.captured.maxDiscountAmount)
        assertEquals(DiscountType.FIXED_AMOUNT, form.captured.discountType)
    }

    @Test
    fun `trung ma hien loi duoi o ma`() = runTest {
        coEvery { createVoucher(any()) } returns AppResult.Failure(AppError.Api(409, "VOUCHER_CODE_USED", "trung"))
        val vm = vm()
        vm.fillValid()
        vm.onEvent(VoucherFormUiEvent.OnSubmit)
        assertEquals(FieldError.Res(R.string.m4_voucher_error_code_used), vm.uiState.value.errors.code)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `sua voucher da dung khoa ma va loai`() = runTest {
        coEvery { getVoucher("v1") } returns AppResult.Success(sampleVoucher("v1", usedCount = 3))
        val vm = vm(editingId = "v1")
        assertTrue(vm.uiState.value.isLocked)
        assertEquals("CODE_v1", vm.uiState.value.code)
        vm.onEvent(VoucherFormUiEvent.OnCodeChanged("KHAC"))
        vm.onEvent(VoucherFormUiEvent.OnTypeChanged(DiscountType.FIXED_AMOUNT))
        assertEquals("CODE_v1", vm.uiState.value.code)
        assertEquals(DiscountType.PERCENT, vm.uiState.value.discountType)
    }

    @Test
    fun `sua giu nguyen ngay goc neu nguoi dung khong doi ngay`() = runTest {
        coEvery { getVoucher("v1") } returns AppResult.Success(sampleVoucher("v1"))
        val form = slot<VoucherForm>()
        coEvery { updateVoucher("v1", capture(form)) } returns AppResult.Success(sampleVoucher("v1"))
        val vm = vm(editingId = "v1")
        vm.onEvent(VoucherFormUiEvent.OnUsageLimitChanged(""))
        vm.onEvent(VoucherFormUiEvent.OnSubmit)
        assertEquals("2026-10-01T00:00:00Z", form.captured.startDate)
        assertEquals("2026-12-31T16:59:59Z", form.captured.endDate)
        assertNull(form.captured.usageLimit)
        coVerify(exactly = 0) { createVoucher(any()) }
    }

    @Test
    fun `VOUCHER_FIELD_LOCKED khoa o va bao loi`() = runTest {
        coEvery { getVoucher("v1") } returns AppResult.Success(sampleVoucher("v1"))
        coEvery { updateVoucher(any(), any()) } returns AppResult.Failure(AppError.Api(409, "VOUCHER_FIELD_LOCKED", "da dung"))
        val vm = vm(editingId = "v1")
        vm.uiEffect.test {
            vm.onEvent(VoucherFormUiEvent.OnSubmit)
            assertEquals(VoucherFormUiEffect.ShowToast("da dung"), awaitItem())
        }
        assertTrue(vm.uiState.value.isLocked)
    }

    @Test
    fun `loi tai du lieu khi sua hien thong bao`() = runTest {
        coEvery { getVoucher("v1") } returns AppResult.Failure(AppError.Network("mat mang"))
        assertEquals("mat mang", vm(editingId = "v1").uiState.value.loadError)
    }
}

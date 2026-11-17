package com.pos.tax.reconciliation.ui.feature.tax.profile

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.MethodSource
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.TaxProfileUpdate
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxProfileUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.SaveTaxProfileUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.profile as profileOf
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M11-S2: hồ sơ thuế. Khóa phương pháp, xác nhận chuyển, lỗi theo mã, giữ dữ liệu khi lỗi, quyền chỉ xem. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxProfileViewModelTest {

    private val getProfile = mockk<GetTaxProfileUseCase>()
    private val saveProfile = mockk<SaveTaxProfileUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getProfile(2026) } returns AppResult.Success(profileOf())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(
        checker: PermissionChecker = taxChecker(manage = true),
        handle: SavedStateHandle = SavedStateHandle(mapOf(ARG_TAX_YEAR to 2026))
    ) = TaxProfileViewModel(handle, checker, fakeClock(), getProfile, saveProfile)

    @Test
    fun `khong co quyen thi khong goi API`() {
        val vm = vm(taxChecker())
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getProfile(any()) }
    }

    @Test
    fun `tai ho so tao ban nhap, chua sua thi khong luu duoc`() {
        val vm = vm()
        val s = vm.uiState.value
        assertNotNull(s.draft)
        assertFalse(s.isDirty)
        assertFalse(s.canSave)
        assertFalse(s.isLoading)
    }

    @Test
    fun `loi tai co nut thu lai`() {
        coEvery { getProfile(2026) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertNotNull(vm.uiState.value.loadError)
        coEvery { getProfile(2026) } returns AppResult.Success(profileOf())
        vm.onEvent(TaxProfileUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertNotNull(vm.uiState.value.draft)
    }

    @Test
    fun `nhap doanh thu nam truoc chi giu chu so, cho phep 0, loi khi vuot tran`() {
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("1.5abc00"))
        assertEquals("1500", vm.uiState.value.draft?.priorYearRevenue)
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("000"))
        assertEquals("0", vm.uiState.value.draft?.priorYearRevenue)
        assertTrue(vm.uiState.value.isDirty)
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("99999999999999"))
        assertEquals(R.string.m11_prof_err_amount_max, vm.uiState.value.priorErrorRes)
        assertFalse(vm.uiState.value.canSave)
    }

    @Test
    fun `ma dia diem chi cho chu so khoang trang va dau, toi da 20 ky tu`() {
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnLocationChanged("HN-01/A.b_c 😀#@!"))
        assertEquals("HN-01/A.b_c ", vm.uiState.value.draft?.locationCode)
        vm.onEvent(TaxProfileUiEvent.OnLocationChanged("a".repeat(30)))
        assertEquals(20, vm.uiState.value.draft?.locationCode?.length)
    }

    @Test
    fun `luu gui du bay truong, rong thanh null, cat khoang trang, giu nguyen co giam VAT da luu`() = runTest {
        coEvery { getProfile(2026) } returns AppResult.Success(profileOf(vatReduction = true))
        val body = slot<TaxProfileUpdate>()
        coEvery { saveProfile(2026, capture(body)) } returns AppResult.Success(profileOf())
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnLocationChanged("  HN-01 "))
        vm.onEvent(TaxProfileUiEvent.OnStartDateChanged(VnDate(2020, 1, 2)))
        vm.onEvent(TaxProfileUiEvent.OnPitReductionChanged(true))
        vm.uiEffect.test {
            vm.onEvent(TaxProfileUiEvent.OnSaveClick)
            assertEquals(TaxProfileUiEffect.Saved(2026), awaitItem())
        }
        assertEquals(
            TaxProfileUpdate(PitMethod.REVENUE_PERCENT, null, VnDate(2020, 1, 2), "HN-01", ProvisionalMode.INDUSTRY_RATE_ON_REVENUE, true, true),
            body.captured
        )
    }

    @Test
    fun `chuyen sang theo loi nhuan phai xac nhan truoc khi luu`() {
        coEvery { saveProfile(any(), any()) } returns AppResult.Success(profileOf(method = PitMethod.PROFIT_BASED, lockedUntil = 2027))
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnMethodSelected(PitMethod.PROFIT_BASED))
        vm.onEvent(TaxProfileUiEvent.OnSaveClick)
        assertTrue(vm.uiState.value.showSwitchConfirm)
        coVerify(exactly = 0) { saveProfile(any(), any()) }
        vm.onEvent(TaxProfileUiEvent.OnDismissSwitch)
        coVerify(exactly = 0) { saveProfile(any(), any()) }
        vm.onEvent(TaxProfileUiEvent.OnSaveClick)
        vm.onEvent(TaxProfileUiEvent.OnConfirmSwitch)
        coVerify(exactly = 1) { saveProfile(2026, match { it.pitMethod == PitMethod.PROFIT_BASED }) }
    }

    @Test
    fun `bi ep theo loi nhuan thi khong doi duoc phuong phap`() {
        coEvery { getProfile(2026) } returns AppResult.Success(
            profileOf(method = PitMethod.PROFIT_BASED, source = MethodSource.FORCED_OVER_3B)
        )
        val vm = vm()
        assertTrue(vm.uiState.value.methodFixed)
        vm.onEvent(TaxProfileUiEvent.OnMethodSelected(PitMethod.REVENUE_PERCENT))
        assertEquals(PitMethod.PROFIT_BASED, vm.uiState.value.draft?.pitMethod)
    }

    @Test
    fun `dang khoa hai nam sau khi chon theo loi nhuan thi khoa phuong phap, het han khoa thi mo`() {
        coEvery { getProfile(2026) } returns AppResult.Success(profileOf(method = PitMethod.PROFIT_BASED, lockedUntil = 2027))
        assertTrue(vm().uiState.value.methodFixed)
        coEvery { getProfile(2028) } returns AppResult.Success(profileOf(year = 2028, method = PitMethod.PROFIT_BASED, lockedUntil = 2027))
        val later = vm(handle = SavedStateHandle(mapOf(ARG_TAX_YEAR to 2028)))
        assertFalse(later.uiState.value.methodFixed)
    }

    @Test
    fun `TAX_METHOD_LOCKED hien duoi phan doan phuong phap va giu du lieu da nhap`() {
        coEvery { saveProfile(any(), any()) } returns AppResult.Failure(apiError("TAX_METHOD_LOCKED"))
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("123"))
        vm.onEvent(TaxProfileUiEvent.OnSaveClick)
        val s = vm.uiState.value
        assertEquals(R.string.m11_prof_err_method_locked, s.methodErrorRes)
        assertEquals("123", s.draft?.priorYearRevenue)
        assertFalse(s.isSaving)
    }

    @Test
    fun `VALIDATION_FAILED gan loi vao dung o theo ten truong`() {
        val details = mapOf<String, Any?>("fields" to listOf(mapOf("field" to "body.location_code", "message" to "x")))
        coEvery { saveProfile(any(), any()) } returns AppResult.Failure(apiError("VALIDATION_FAILED", 400, details))
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnLocationChanged("HN"))
        vm.onEvent(TaxProfileUiEvent.OnSaveClick)
        assertEquals(R.string.m11_prof_err_location, vm.uiState.value.locationErrorRes)
        assertNull(vm.uiState.value.priorErrorRes)
    }

    @Test
    fun `loi mang khi luu thi bao nhe, giu du lieu va cho luu lai`() = runTest {
        coEvery { saveProfile(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("5"))
        vm.uiEffect.test {
            vm.onEvent(TaxProfileUiEvent.OnSaveClick)
            assertEquals(TaxProfileUiEffect.ShowMessage(R.string.m11_err_network), awaitItem())
        }
        assertEquals("5", vm.uiState.value.draft?.priorYearRevenue)
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun `chi tax view thi khong sua duoc va khong luu duoc`() {
        val vm = vm(taxChecker(view = true))
        assertFalse(vm.uiState.value.editable)
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("9"))
        assertEquals("", vm.uiState.value.draft?.priorYearRevenue)
        vm.onEvent(TaxProfileUiEvent.OnSaveClick)
        coVerify(exactly = 0) { saveProfile(any(), any()) }
    }

    @Test
    fun `chi tax view va chua co ho so thi hien dong chua co ho so`() {
        coEvery { getProfile(2026) } returns AppResult.Success(profileOf(exists = false))
        assertTrue(vm(taxChecker(view = true)).uiState.value.viewOnlyEmpty)
        assertFalse(vm(taxChecker(manage = true)).uiState.value.viewOnlyEmpty)
    }

    @Test
    fun `het han hoac mat mang thi nut luu mo nhung van gõ duoc`() {
        val vm = vm(taxChecker(manage = true, readOnly = true))
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("7"))
        assertEquals("7", vm.uiState.value.draft?.priorYearRevenue)
        assertFalse(vm.uiState.value.canSave)
        val vm2 = vm()
        vm2.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("7"))
        assertTrue(vm2.uiState.value.canSave)
        vm2.onEvent(TaxProfileUiEvent.OnConnectivityChanged(false))
        assertFalse(vm2.uiState.value.canSave)
    }

    @Test
    fun `thoat khi dang sua do thi hoi bo thay doi, khong sua thi dong ngay`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(TaxProfileUiEvent.OnBackClick)
            assertEquals(TaxProfileUiEffect.Close, awaitItem())
            vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("1"))
            vm.onEvent(TaxProfileUiEvent.OnBackClick)
            assertTrue(vm.uiState.value.showDiscardConfirm)
            vm.onEvent(TaxProfileUiEvent.OnDiscardStay)
            assertFalse(vm.uiState.value.showDiscardConfirm)
            vm.onEvent(TaxProfileUiEvent.OnBackClick)
            vm.onEvent(TaxProfileUiEvent.OnDiscardConfirm)
            assertEquals(TaxProfileUiEffect.Close, awaitItem())
        }
    }

    @Test
    fun `ban nhap duoc giu trong SavedStateHandle va khoi phuc`() {
        val handle = SavedStateHandle(mapOf(ARG_TAX_YEAR to 2026))
        val vm = vm(handle = handle)
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("42"))
        val again = vm(handle = handle)
        assertEquals("42", again.uiState.value.draft?.priorYearRevenue)
        assertTrue(again.uiState.value.isDirty)
    }

    @Test
    fun `quy tac thuan, sanitize va khoa`() {
        assertEquals("", TaxProfileRules.sanitizeAmount("abc"))
        assertEquals("0", TaxProfileRules.sanitizeAmount("0"))
        assertEquals("12345678901234", TaxProfileRules.sanitizeAmount("123456789012345678"))
        assertNull(TaxProfileRules.parseAmount(""))
        assertEquals(0L, TaxProfileRules.parseAmount("0"))
        assertNull(TaxProfileRules.parseAmount("10000000000001"))
        assertNull(TaxProfileRules.locationForSubmit("   "))
        assertTrue(TaxProfileRules.needsSwitchConfirm(PitMethod.REVENUE_PERCENT, PitMethod.PROFIT_BASED))
        assertFalse(TaxProfileRules.needsSwitchConfirm(PitMethod.PROFIT_BASED, PitMethod.PROFIT_BASED))
    }

    @Test
    fun `ma phuong phap la tu may chu thi chan nut Luu va khong ghi de gia tri that`() {
        coEvery { getProfile(2026) } returns AppResult.Success(profileOf(method = PitMethod.UNKNOWN))
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("5"))
        assertTrue(vm.uiState.value.isDirty)
        assertTrue(vm.uiState.value.hasUnknownEnum)
        assertFalse(vm.uiState.value.canSave)
        vm.onEvent(TaxProfileUiEvent.OnSaveClick)
        coVerify(exactly = 0) { saveProfile(any(), any()) }
    }

    @Test
    fun `kieu tam nop la tu may chu cung chan nut Luu`() {
        coEvery { getProfile(2026) } returns AppResult.Success(profileOf().copy(provisionalMode = ProvisionalMode.UNKNOWN))
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("5"))
        assertTrue(vm.uiState.value.hasUnknownEnum)
        assertFalse(vm.uiState.value.canSave)
    }

    @Test
    fun `mat quyen roi co lai thi tai lai ho so`() {
        val checker = taxChecker(manage = true)
        val vm = vm(checker)
        coVerify(exactly = 1) { getProfile(2026) }
        checker.update(emptyList())
        assertNull(vm.uiState.value.profile)
        assertTrue(vm.uiState.value.noPermission)
        checker.update(listOf("tax.manage"))
        coVerify(exactly = 2) { getProfile(2026) }
        assertNotNull(vm.uiState.value.profile)
    }

    @Test
    fun `loi validation, cau chung cho prior_year_revenue va con tro ve o loi dau tien`() = runTest {
        val details = mapOf<String, Any?>(
            "fields" to listOf(
                mapOf("field" to "body.location_code", "message" to "x"),
                mapOf("field" to "body.prior_year_revenue", "message" to "y")
            )
        )
        coEvery { saveProfile(any(), any()) } returns AppResult.Failure(apiError("VALIDATION_FAILED", 400, details))
        val vm = vm()
        vm.onEvent(TaxProfileUiEvent.OnPriorRevenueChanged("5"))
        vm.uiEffect.test {
            vm.onEvent(TaxProfileUiEvent.OnSaveClick)
            assertEquals(TaxProfileUiEffect.FocusField(ProfileField.PRIOR_REVENUE), awaitItem())
        }
        assertEquals(R.string.m11_prof_err_field, vm.uiState.value.priorErrorRes)
        assertEquals(R.string.m11_prof_err_location, vm.uiState.value.locationErrorRes)
    }
}

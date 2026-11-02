package com.pos.tax.reconciliation.ui.feature.warranty

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.share.WarrantySharer
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.data.local.memory.WarrantyItemCache
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.usecase.warranty.GetWarrantyUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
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

/** M6-W2: hiện ngay dữ liệu từ thẻ rồi làm mới; 404 và id sai quay về danh sách; chia sẻ ảnh. */
@OptIn(ExperimentalCoroutinesApi::class)
class WarrantyDetailViewModelTest {
    private val getUc = mockk<GetWarrantyUseCase>()
    private val sharer = mockk<WarrantySharer>()
    private val clock = mockk<AppClock>().also { every { it.nowMillis() } returns 1_793_000_000_000L }
    private val cache = WarrantyItemCache()
    private val id = "7b6e1b0e-0000-4000-8000-000000000001"

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getUc(id) } returns AppResult.Success(warrantyItem(id, WarrantyStatus.EXPIRING, 5))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(argId: String = id, allowed: Boolean = true) = WarrantyDetailViewModel(
        SavedStateHandle(mapOf(ARG_INVOICE_DETAIL_ID to argId)),
        PermissionChecker().apply { update(if (allowed) listOf(Permissions.SALE_CREATE) else emptyList()) },
        clock, cache, getUc, sharer
    )

    @Test
    fun `co du lieu tu the thi hien ngay khong khung xuong, roi cap nhat trang thai moi`() {
        cache.put(warrantyItem(id, WarrantyStatus.ACTIVE, 100), 1L)
        val vm = vm()
        // Unconfined: làm mới đã xong; trạng thái đã đổi theo máy chủ (không nháy khung xương).
        assertEquals(WarrantyStatus.EXPIRING, vm.uiState.value.item?.status)
        assertFalse(vm.uiState.value.isLoading)
        coVerify(exactly = 1) { getUc(id) }
    }

    @Test
    fun `khong co du lieu san thi tai va hien noi dung`() {
        val vm = vm()
        assertNotNull(vm.uiState.value.item)
        assertFalse(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.loadError)
    }

    @Test
    fun `404 quay ve danh sach`() = runTest {
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Api(404, "NOT_FOUND", "x"))
        val vm = vm()
        vm.uiEffect.test { assertEquals(WarrantyDetailUiEffect.NotFound, awaitItem()) }
        assertTrue(vm.uiState.value.notFound)
    }

    @Test
    fun `id khong phai UUID quay ve ma khong goi API`() = runTest {
        val vm = vm(argId = "abc")
        vm.uiEffect.test { assertEquals(WarrantyDetailUiEffect.NotFound, awaitItem()) }
        coVerify(exactly = 0) { getUc(any()) }
    }

    @Test
    fun `chua co du lieu ma loi mang thi hien loi va thu lai duoc`() {
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(WarrantyLoadError.Network, vm.uiState.value.loadError)
        assertNull(vm.uiState.value.item)
        coEvery { getUc(id) } returns AppResult.Success(warrantyItem(id))
        vm.onEvent(WarrantyDetailUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertNotNull(vm.uiState.value.item)
    }

    @Test
    fun `da co du lieu tu the ma lam moi loi thi giu du lieu va danh dau cu`() = runTest {
        cache.put(warrantyItem(id), 1L)
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.uiEffect.test { assertEquals(WarrantyDetailUiEffect.RefreshFailed, awaitItem()) }
        assertNotNull(vm.uiState.value.item)
        assertTrue(vm.uiState.value.refreshFailed)
        assertTrue(vm.uiState.value.showStale)
        assertNull(vm.uiState.value.loadError)
    }

    @Test
    fun `thieu quyen khong goi API`() {
        val vm = vm(allowed = false)
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getUc(any()) }
    }

    @Test
    fun `chia se anh loi thi bao va cho thu lai, khong treo`() = runTest {
        coEvery { sharer.create(any(), any()) } throws RuntimeException("io")
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(WarrantyDetailUiEvent.OnShare)
            assertEquals(WarrantyDetailUiEffect.ShareFailed, awaitItem())
        }
        assertFalse(vm.uiState.value.isSharing)
        assertTrue(vm.uiState.value.canShare)
    }

    @Test
    fun `chia se chi khi co du lieu`() {
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(WarrantyDetailUiEvent.OnShare)
        coVerify(exactly = 0) { sharer.create(any(), any()) }
        assertFalse(vm.uiState.value.canShare)
    }

    @Test
    fun `uuid hop le va khong hop le`() {
        assertTrue(WarrantyDetailViewModel.isUuid(id))
        assertFalse(WarrantyDetailViewModel.isUuid("123"))
        assertFalse(WarrantyDetailViewModel.isUuid("$id; DROP"))
    }

    @Test
    fun `400 VALIDATION_FAILED cua invoice_detail_id cung quay ve danh sach nhu 404`() = runTest {
        coEvery { getUc(id) } returns AppResult.Failure(
            AppError.Api(400, "VALIDATION_FAILED", "x", details = mapOf("fields" to listOf(mapOf("field" to "invoice_detail_id"))))
        )
        val vm = vm()
        vm.uiEffect.test { assertEquals(WarrantyDetailUiEffect.NotFound, awaitItem()) }
        assertTrue(vm.uiState.value.notFound)
    }

    @Test
    fun `403 PERMISSION_DENIED tu may chu hien khong co quyen, khong thu lai, khong chia se`() {
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Api(403, "PERMISSION_DENIED", "x"))
        val vm = vm()
        assertTrue(vm.uiState.value.noPermission)
        assertNull(vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.isLoading)
        vm.onEvent(WarrantyDetailUiEvent.OnRetry)
        coVerify(exactly = 1) { getUc(id) }
    }

    @Test
    fun `403 khi da co du lieu tu the van hien khong co quyen`() {
        cache.put(warrantyItem(id), 1L)
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Api(403, "PERMISSION_DENIED", "x"))
        assertTrue(vm().uiState.value.noPermission)
    }

    // ---- SEC-M6: 404/400 bỏ dữ liệu khỏi màn và kho kể cả khi đã có từ thẻ ----

    @Test
    fun `404 khi item lay tu kho thi dat item null, xoa muc khoi kho va quay ve`() = runTest {
        cache.put(warrantyItem(id), 1L)
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Api(404, "NOT_FOUND", "x"))
        val vm = vm()
        vm.uiEffect.test { assertEquals(WarrantyDetailUiEffect.NotFound, awaitItem()) }
        assertNull(vm.uiState.value.item)
        assertNull(cache.get(id))
        assertTrue(vm.uiState.value.notFound)
        assertFalse(vm.uiState.value.canShare)
    }

    @Test
    fun `400 id sai khi co du lieu kho cung xoa muc va item null`() = runTest {
        cache.put(warrantyItem(id), 1L)
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Api(400, "VALIDATION_FAILED", "x"))
        val vm = vm()
        vm.uiEffect.test { assertEquals(WarrantyDetailUiEffect.NotFound, awaitItem()) }
        assertNull(vm.uiState.value.item)
        assertNull(cache.get(id))
    }

    @Test
    fun `lam moi thanh cong cap nhat kho kem thoi diem du lieu`() {
        val vm = vm()
        assertEquals(1_793_000_000_000L, vm.uiState.value.dataMillis)
        assertEquals(1_793_000_000_000L, cache.get(id)?.loadedAtMillis)
    }

    // ---- 5b: ảnh chia sẻ ghi đúng thời điểm của dữ liệu ----

    @Test
    fun `chia se sau khi lam moi thanh cong dung moc du lieu va khong viewedOnly`() = runTest {
        val opts = slot<com.pos.tax.reconciliation.core.share.WarrantyShareOptions>()
        coEvery { sharer.create(any(), capture(opts)) } throws RuntimeException("stop")
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(WarrantyDetailUiEvent.OnShare)
            assertEquals(WarrantyDetailUiEffect.ShareFailed, awaitItem())
        }
        assertEquals(1_793_000_000_000L, opts.captured.asOfMillis)
        assertFalse(opts.captured.viewedOnly)
    }

    @Test
    fun `lam moi that bai thi anh ghi tai thoi diem xem cua du lieu cu, khong phai hom nay`() = runTest {
        cache.put(warrantyItem(id), 1_700_000_000_000L)
        coEvery { getUc(id) } returns AppResult.Failure(AppError.Network())
        val opts = slot<com.pos.tax.reconciliation.core.share.WarrantyShareOptions>()
        coEvery { sharer.create(any(), capture(opts)) } throws RuntimeException("stop")
        val vm = vm()
        vm.uiEffect.test {
            assertEquals(WarrantyDetailUiEffect.RefreshFailed, awaitItem())
            vm.onEvent(WarrantyDetailUiEvent.OnShare)
            assertEquals(WarrantyDetailUiEffect.ShareFailed, awaitItem())
        }
        assertEquals(1_700_000_000_000L, opts.captured.asOfMillis)
        assertTrue(opts.captured.viewedOnly)
    }

    @Test
    fun `quyen chua nap thi W2 cho roi moi goi API, khong ket luan khong quyen`() = runTest {
        Dispatchers.setMain(kotlinx.coroutines.test.StandardTestDispatcher(testScheduler))
        val perms = PermissionChecker()
        val vm = WarrantyDetailViewModel(SavedStateHandle(mapOf(ARG_INVOICE_DETAIL_ID to id)), perms, clock, cache, getUc, sharer)
        testScheduler.runCurrent()
        assertFalse(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getUc(any()) }
        perms.update(listOf(Permissions.SALE_CREATE))
        testScheduler.advanceUntilIdle()
        coVerify(exactly = 1) { getUc(id) }
        assertNotNull(vm.uiState.value.item)
    }
}

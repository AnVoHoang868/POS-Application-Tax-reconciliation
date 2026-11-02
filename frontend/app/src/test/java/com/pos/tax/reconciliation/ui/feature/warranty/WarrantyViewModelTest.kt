package com.pos.tax.reconciliation.ui.feature.warranty

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyBrowse
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.data.local.memory.WarrantyItemCache
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.usecase.warranty.ListWarrantyUseCase
import com.pos.tax.reconciliation.domain.usecase.warranty.SearchWarrantyUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.withContext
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

/** M6-W1: duyệt theo tab, tìm khi bấm Tìm, quét, phân trang, mất mạng, quyền, đổi ngày. */
@OptIn(ExperimentalCoroutinesApi::class)
class WarrantyViewModelTest {
    private val listUc = mockk<ListWarrantyUseCase>()
    private val searchUc = mockk<SearchWarrantyUseCase>()
    private var now = 1_793_000_000_000L // 2026-10-26 ~ giữa ngày giờ VN
    private val clock = mockk<AppClock>().also { every { it.nowMillis() } answers { now } }
    private val cache = WarrantyItemCache()

    private fun page(items: List<WarrantyItem> = listOf(warrantyItem("a")), next: String? = null, total: Long? = null) =
        AppResult.Success(PagedResult(items, next, total ?: items.size.toLong()))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { listUc(any(), any()) } returns page()
        coEvery { searchUc(any(), any()) } returns page(listOf(warrantyItem("s")))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun checker(allowed: Boolean = true) =
        PermissionChecker().apply { update(if (allowed) listOf(Permissions.SALE_CREATE) else emptyList()) }

    private fun vm(handle: SavedStateHandle = SavedStateHandle(), perms: PermissionChecker = checker()) =
        WarrantyViewModel(handle, perms, clock, cache, searchUc, listUc)

    @Test
    fun `mo man tai tab Con bao hanh voi limit mac dinh va khong tu tim`() {
        val vm = vm()
        val s = vm.uiState.value
        assertEquals(WarrantyBrowse.ACTIVE, s.browse)
        assertEquals(listOf("a"), s.items.map { it.invoiceDetailId })
        assertFalse(s.isSearchMode)
        coVerify(exactly = 1) { listUc(WarrantyStatus.ACTIVE, null) }
        coVerify(exactly = 0) { searchUc(any(), any()) }
    }

    @Test
    fun `go chu khong tim, chi tim khi bam Tim`() {
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("sn-1"))
        coVerify(exactly = 0) { searchUc(any(), any()) }
        vm.onEvent(WarrantyUiEvent.OnSearch)
        coVerify(exactly = 1) { searchUc("sn-1", null) }
        assertEquals("sn-1", vm.uiState.value.activeQuery)
        assertEquals(listOf("s"), vm.uiState.value.items.map { it.invoiceDetailId })
    }

    @Test
    fun `o rong hoac chi khoang trang thi nut Tim mo va phim Tim khong gui`() {
        val vm = vm()
        assertFalse(vm.uiState.value.canSearch)
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("   "))
        assertFalse(vm.uiState.value.canSearch)
        vm.onEvent(WarrantyUiEvent.OnSearch)
        coVerify(exactly = 0) { searchUc(any(), any()) }
    }

    @Test
    fun `gui q da cat khoang trang va loc ky tu cam khi go`() {
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("  SN‮-1  "))
        assertEquals("  SN-1  ", vm.uiState.value.queryText)
        vm.onEvent(WarrantyUiEvent.OnSearch)
        coVerify { searchUc("SN-1", null) }
    }

    @Test
    fun `dan qua 100 ky tu thi cat va bao`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(WarrantyUiEvent.OnQueryChanged("X".repeat(130)))
            assertEquals(100, vm.uiState.value.queryText.length)
            assertEquals(WarrantyUiEffect.ShowMessage(R.string.m6_input_trimmed), awaitItem())
        }
    }

    @Test
    fun `doi tab goi dung status va bo cursor cu, bam lai chip ve tab mac dinh`() {
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnBrowseSelected(WarrantyBrowse.EXPIRING))
        coVerify { listUc(WarrantyStatus.EXPIRING, null) }
        vm.onEvent(WarrantyUiEvent.OnBrowseSelected(WarrantyBrowse.RETURNED))
        coVerify { listUc(WarrantyStatus.RETURNED, null) }
        vm.onEvent(WarrantyUiEvent.OnBrowseSelected(null))
        assertEquals(WarrantyBrowse.ACTIVE, vm.uiState.value.browse)
    }

    @Test
    fun `phan trang dung cursor, khong tai trung, dung khi het cursor`() {
        coEvery { listUc(WarrantyStatus.ACTIVE, null) } returns page(listOf(warrantyItem("1")), next = "c2", total = 3)
        coEvery { listUc(WarrantyStatus.ACTIVE, "c2") } returns page(listOf(warrantyItem("2"), warrantyItem("1")), next = null, total = 3)
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnLoadMore)
        vm.onEvent(WarrantyUiEvent.OnLoadMore)
        assertEquals(listOf("1", "2"), vm.uiState.value.items.map { it.invoiceDetailId })
        assertNull(vm.uiState.value.nextCursor)
        coVerify(exactly = 1) { listUc(WarrantyStatus.ACTIVE, "c2") }
    }

    @Test
    fun `loi trang ke giu cac muc da tai va cho thu lai`() {
        coEvery { listUc(WarrantyStatus.ACTIVE, null) } returns page(listOf(warrantyItem("1")), next = "c2")
        coEvery { listUc(WarrantyStatus.ACTIVE, "c2") } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnLoadMore)
        assertTrue(vm.uiState.value.loadMoreError)
        assertEquals(1, vm.uiState.value.items.size)
        coEvery { listUc(WarrantyStatus.ACTIVE, "c2") } returns page(listOf(warrantyItem("2")))
        vm.onEvent(WarrantyUiEvent.OnRetryLoadMore)
        assertFalse(vm.uiState.value.loadMoreError)
        assertEquals(2, vm.uiState.value.items.size)
    }

    @Test
    fun `loi mang trang dau cho khoi loi va giu o tim`() {
        coEvery { listUc(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(WarrantyLoadError.Network, vm.uiState.value.loadError)
        assertTrue(vm.uiState.value.items.isEmpty())
        coEvery { listUc(any(), any()) } returns page()
        vm.onEvent(WarrantyUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
    }

    @Test
    fun `loi 5xx la loi may chu, khong hien chuoi ky thuat`() {
        coEvery { listUc(any(), any()) } returns AppResult.Failure(AppError.Api(500, "INTERNAL_ERROR", "boom"))
        assertEquals(WarrantyLoadError.Server, vm().uiState.value.loadError)
    }

    @Test
    fun `400 cua q hien duoi o tim, ve che do duyet va khong co thu lai`() = runTest {
        coEvery { searchUc(any(), any()) } returns AppResult.Failure(AppError.Api(400, "VALIDATION_FAILED", "x"))
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("abc"))
        vm.onEvent(WarrantyUiEvent.OnSearch)
        assertEquals(R.string.m6_err_query_invalid, vm.uiState.value.queryErrorRes)
        assertFalse(vm.uiState.value.isSearchMode)
        assertEquals("abc", vm.uiState.value.queryText)
    }

    @Test
    fun `403 PERMISSION_DENIED thay vung noi dung bang khong co quyen`() {
        coEvery { listUc(any(), any()) } returns AppResult.Failure(AppError.Api(403, "PERMISSION_DENIED", "x"))
        val s = vm().uiState.value
        assertTrue(s.noPermission)
        assertTrue(s.items.isEmpty())
    }

    @Test
    fun `thieu quyen sale create thi khong goi API nao`() {
        val vm = vm(perms = checker(false))
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { listUc(any(), any()) }
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("a"))
        vm.onEvent(WarrantyUiEvent.OnSearch)
        coVerify(exactly = 0) { searchUc(any(), any()) }
    }

    @Test
    fun `xoa o tim khi dang o che do tim ve duyet giu tab`() {
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnBrowseSelected(WarrantyBrowse.EXPIRED))
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("sn"))
        vm.onEvent(WarrantyUiEvent.OnSearch)
        vm.onEvent(WarrantyUiEvent.OnClear)
        assertEquals("", vm.uiState.value.queryText)
        assertFalse(vm.uiState.value.isSearchMode)
        assertEquals(WarrantyBrowse.EXPIRED, vm.uiState.value.browse)
    }

    @Test
    fun `quet hop le dien vao o va tim ngay`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(WarrantyUiEvent.OnScanned(" SN-889922 "))
            assertEquals(WarrantyUiEffect.ShowMessage(R.string.m6_scanned_toast, "SN-889922"), awaitItem())
        }
        coVerify { searchUc("SN-889922", null) }
        assertEquals("SN-889922", vm.uiState.value.queryText)
    }

    @Test
    fun `quet ma co ky tu cam khong tu gui, dien ban loc va bao loi duoi o`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(WarrantyUiEvent.OnScanned("SN​-1"))
            assertEquals(WarrantyUiEffect.FocusQuery, awaitItem())
        }
        assertEquals("SN-1", vm.uiState.value.queryText)
        assertEquals(R.string.m6_err_scan_invalid, vm.uiState.value.queryErrorRes)
        coVerify(exactly = 0) { searchUc(any(), any()) }
    }

    @Test
    fun `mat mang khi bam Tim khong gui, bao duoi o va giu q`() {
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnConnectivityChanged(false))
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("sn"))
        vm.onEvent(WarrantyUiEvent.OnSearch)
        assertEquals(R.string.m6_err_offline_search, vm.uiState.value.queryErrorRes)
        assertEquals("sn", vm.uiState.value.queryText)
        coVerify(exactly = 0) { searchUc(any(), any()) }
    }

    @Test
    fun `mat mang khi dang xem ket qua danh dau du lieu cu`() {
        val vm = vm()
        assertFalse(vm.uiState.value.showStale)
        vm.onEvent(WarrantyUiEvent.OnConnectivityChanged(false))
        assertTrue(vm.uiState.value.showStale)
        vm.onEvent(WarrantyUiEvent.OnConnectivityChanged(true))
        assertFalse(vm.uiState.value.showStale)
    }

    @Test
    fun `doi ngay Viet Nam khi quay lai thi tai lai trang dau`() {
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnResumed)
        coVerify(exactly = 1) { listUc(WarrantyStatus.ACTIVE, null) }
        now += 24 * 3_600_000L
        vm.onEvent(WarrantyUiEvent.OnResumed)
        coVerify(exactly = 2) { listUc(WarrantyStatus.ACTIVE, null) }
    }

    @Test
    fun `chu truy van va tab song qua thu hoi tien trinh, khong luu danh sach`() {
        val handle = SavedStateHandle()
        val vm1 = vm(handle)
        vm1.onEvent(WarrantyUiEvent.OnBrowseSelected(WarrantyBrowse.EXPIRING))
        vm1.onEvent(WarrantyUiEvent.OnQueryChanged("sn-1"))
        vm1.onEvent(WarrantyUiEvent.OnSearch)
        val vm2 = vm(handle)
        assertEquals("sn-1", vm2.uiState.value.queryText)
        assertEquals("sn-1", vm2.uiState.value.activeQuery)
        assertEquals(WarrantyBrowse.EXPIRING, vm2.uiState.value.browse)
        coVerify(atLeast = 2) { searchUc("sn-1", null) }
    }

    @Test
    fun `chon the luu vao kho va mo chi tiet`() = runTest {
        val vm = vm()
        val item = warrantyItem("x")
        vm.uiEffect.test {
            vm.onEvent(WarrantyUiEvent.OnItemClicked(item))
            assertEquals(WarrantyUiEffect.NavigateToDetail("x"), awaitItem())
        }
        assertEquals(item, cache.get("x")?.item)
    }

    @Test
    fun `chi tiet khong tim thay quay ve thi bao va tai lai`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(WarrantyUiEvent.OnDetailNotFound)
            assertEquals(WarrantyUiEffect.ShowMessage(R.string.m6_detail_not_found), awaitItem())
        }
        coVerify(exactly = 2) { listUc(WarrantyStatus.ACTIVE, null) }
    }

    @Test
    fun `nhap tay tu W3 dua con tro vao o tim`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(WarrantyUiEvent.OnManualEntry)
            assertEquals(WarrantyUiEffect.FocusQuery, awaitItem())
        }
    }

    @Test
    fun `tim khong thay tra ve rong khong phai loi`() {
        coEvery { searchUc(any(), any()) } returns page(emptyList())
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("zzz"))
        vm.onEvent(WarrantyUiEvent.OnSearch)
        assertTrue(vm.uiState.value.isEmptyResult)
        assertNull(vm.uiState.value.loadError)
    }

    // ---- CR-M6-01: yêu cầu chồng nhau, chỉ phản hồi mới nhất ----

    @Test
    fun `bam Tim lan hai khi lan truoc chua xong van gui, ket qua cua B thang du A tra ve sau`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        coEvery { listUc(any(), any()) } returns page()
        coEvery { searchUc("A", null) } coAnswers { delay(1_000); page(listOf(warrantyItem("A"))) }
        coEvery { searchUc("B", null) } coAnswers { delay(100); page(listOf(warrantyItem("B"))) }
        val vm = vm()
        advanceUntilIdle()
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("A"))
        vm.onEvent(WarrantyUiEvent.OnSearch)
        assertTrue(vm.uiState.value.isLoading)
        // Bấm Tìm lần hai trong khi A còn đang chạy: vẫn phải gửi (canSearch không còn chặn isLoading).
        assertTrue(vm.uiState.value.canSearch)
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("B"))
        vm.onEvent(WarrantyUiEvent.OnSearch)
        advanceUntilIdle()
        assertEquals("B", vm.uiState.value.activeQuery)
        assertEquals(listOf("B"), vm.uiState.value.items.map { it.invoiceDetailId })
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `phan hoi cu den sau khong ghi de ngay ca khi khong the huy`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        coEvery { listUc(any(), any()) } returns page()
        // A không cancellable (mô phỏng use case bỏ qua hủy) nhưng đến sau B.
        coEvery { searchUc("A", null) } coAnswers { withContext(NonCancellable) { delay(1_000) }; page(listOf(warrantyItem("A"))) }
        coEvery { searchUc("B", null) } coAnswers { delay(10); page(listOf(warrantyItem("B"))) }
        val vm = vm()
        advanceUntilIdle()
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("A")); vm.onEvent(WarrantyUiEvent.OnSearch)
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("B")); vm.onEvent(WarrantyUiEvent.OnSearch)
        advanceUntilIdle()
        assertEquals(listOf("B"), vm.uiState.value.items.map { it.invoiceDetailId })
    }

    @Test
    fun `go q roi bam phim Tim khi tab dau dang tai van gui`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        coEvery { listUc(any(), any()) } coAnswers { delay(5_000); page() }
        coEvery { searchUc("SN-1", null) } returns page(listOf(warrantyItem("s1")))
        val vm = vm()
        assertTrue(vm.uiState.value.isLoading)
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("SN-1"))
        vm.onEvent(WarrantyUiEvent.OnSearch)
        advanceUntilIdle()
        coVerify(exactly = 1) { searchUc("SN-1", null) }
        assertEquals(listOf("s1"), vm.uiState.value.items.map { it.invoiceDetailId })
    }

    @Test
    fun `tab khong bi khoa khi dang tai, doi tab huy yeu cau cu`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        coEvery { listUc(WarrantyStatus.ACTIVE, null) } coAnswers { delay(5_000); page(listOf(warrantyItem("act"))) }
        coEvery { listUc(WarrantyStatus.EXPIRED, null) } coAnswers { delay(10); page(listOf(warrantyItem("exp", WarrantyStatus.EXPIRED, -1))) }
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnBrowseSelected(WarrantyBrowse.EXPIRED))
        advanceUntilIdle()
        assertEquals(WarrantyBrowse.EXPIRED, vm.uiState.value.browse)
        assertEquals(listOf("exp"), vm.uiState.value.items.map { it.invoiceDetailId })
    }

    // ---- CR-M6-02: 429 không xóa danh sách ----

    @Test
    fun `429 giu nguyen items total cursor va dua ve man hinh truoc, isEmptyResult false`() = runTest {
        coEvery { listUc(WarrantyStatus.ACTIVE, null) } returns page(listOf(warrantyItem("1"), warrantyItem("2")), next = "c2", total = 9)
        val vm = vm()
        val before = vm.uiState.value
        coEvery { searchUc(any(), any()) } returns AppResult.Failure(AppError.Api(429, "RATE_LIMITED", "x"))
        vm.uiEffect.test {
            vm.onEvent(WarrantyUiEvent.OnQueryChanged("zzz"))
            vm.onEvent(WarrantyUiEvent.OnSearch)
            assertEquals(WarrantyUiEffect.ShowMessage(R.string.m6_err_rate_limited), awaitItem())
        }
        val after = vm.uiState.value
        assertEquals(before.items, after.items)
        assertEquals(before.total, after.total)
        assertEquals("c2", after.nextCursor)
        assertFalse(after.isSearchMode)
        assertFalse(after.isEmptyResult)
        assertTrue(after.rateLimited)
        assertNull(after.loadError)
    }

    @Test
    fun `429 o lan lam moi keo xuong cung giu danh sach`() {
        coEvery { listUc(any(), any()) } returns page(listOf(warrantyItem("1")))
        val vm = vm()
        coEvery { listUc(any(), any()) } returns AppResult.Failure(AppError.Api(429, "RATE_LIMITED", "x"))
        vm.onEvent(WarrantyUiEvent.OnRefresh)
        assertEquals(listOf("1"), vm.uiState.value.items.map { it.invoiceDetailId })
        assertFalse(vm.uiState.value.isRefreshing)
    }

    @Test
    fun `429 o lan tai dau tien khi chua co du lieu thi hien loi, khong rong gia`() {
        coEvery { listUc(any(), any()) } returns AppResult.Failure(AppError.Api(429, "RATE_LIMITED", "x"))
        val s = vm().uiState.value
        assertEquals(WarrantyLoadError.Server, s.loadError)
        assertFalse(s.isEmptyResult)
    }

    // ---- 5a: tóm tắt ổn định khi cuộn; 5d: toast cắt chỉ khi dán ----

    @Test
    fun `tom tat con va het bao hanh tinh tu trang dau, khong doi khi tai them`() {
        coEvery { listUc(WarrantyStatus.ACTIVE, null) } returns page(
            listOf(warrantyItem("1"), warrantyItem("2", WarrantyStatus.EXPIRED, -2)), next = "c2", total = 3
        )
        coEvery { listUc(WarrantyStatus.ACTIVE, "c2") } returns page(listOf(warrantyItem("3"), warrantyItem("4")))
        val vm = vm()
        val mix = vm.uiState.value.mix
        assertEquals(StatusMix(1, 1), mix)
        vm.onEvent(WarrantyUiEvent.OnLoadMore)
        assertEquals(mix, vm.uiState.value.mix)
    }

    @Test
    fun `go phim thu 101 khong bao cat, chi dan moi bao`() = runTest {
        val vm = vm()
        vm.onEvent(WarrantyUiEvent.OnQueryChanged("X".repeat(100)))
        vm.uiEffect.test {
            vm.onEvent(WarrantyUiEvent.OnQueryChanged("X".repeat(101)))
            expectNoEvents()
            vm.onEvent(WarrantyUiEvent.OnQueryChanged("X".repeat(150)))
            assertEquals(WarrantyUiEffect.ShowMessage(R.string.m6_input_trimmed), awaitItem())
        }
        assertEquals(100, vm.uiState.value.queryText.length)
    }

    // ---- M6-BUG-01: quyền chưa nạp sau thu hồi tiến trình ----

    @Test
    fun `quyen chua nap thi khong ket luan khong co quyen, cho nap xong roi moi tai`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val perms = PermissionChecker() // chưa update: loaded = false (như sau am kill)
        val handle = SavedStateHandle(mapOf(KEY_QUERY_TEXT to "sn-1", KEY_ACTIVE_QUERY to "sn-1"))
        val vm = vm(handle, perms)
        runCurrent()
        assertFalse(vm.uiState.value.noPermission)
        assertTrue(vm.uiState.value.isLoading)
        assertEquals("sn-1", vm.uiState.value.queryText)
        coVerify(exactly = 0) { searchUc(any(), any()) }
        perms.update(listOf(Permissions.SALE_CREATE))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        coVerify(exactly = 1) { searchUc("sn-1", null) }
        assertEquals("sn-1", vm.uiState.value.activeQuery)
    }

    @Test
    fun `quyen nap xong nhung thieu sale create thi moi hien khong co quyen`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val perms = PermissionChecker()
        val vm = vm(SavedStateHandle(), perms)
        runCurrent()
        assertFalse(vm.uiState.value.noPermission)
        perms.update(listOf(Permissions.REPORT_VIEW))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { listUc(any(), any()) }
    }

    @Test
    fun `cho quyen qua han thi hien loi mang co thu lai, khong ket luan khong quyen`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val perms = PermissionChecker()
        val vm = vm(SavedStateHandle(), perms)
        advanceTimeBy(21_000)
        assertEquals(WarrantyLoadError.Network, vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.noPermission)
        perms.update(listOf(Permissions.SALE_CREATE))
        vm.onEvent(WarrantyUiEvent.OnRetry)
        advanceUntilIdle()
        assertNull(vm.uiState.value.loadError)
        assertEquals(1, vm.uiState.value.items.size)
    }
}

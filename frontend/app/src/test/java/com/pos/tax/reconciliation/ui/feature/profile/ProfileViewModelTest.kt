package com.pos.tax.reconciliation.ui.feature.profile

import android.content.Context
import android.net.Uri
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UpdateProfileParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.store.Store
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.UpdateProfileUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.UploadAvatarUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetStoreUseCase
import com.pos.tax.reconciliation.ui.feature.products.form.ProductImageProcessor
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
import java.io.File

/** Hồ sơ cá nhân: nạp, sửa họ tên / số điện thoại / email, đổi ảnh đại diện. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    private val context = mockk<Context>()
    private val getCurrentUser = mockk<GetCurrentUserUseCase>()
    private val getStore = mockk<GetStoreUseCase>()
    private val updateProfile = mockk<UpdateProfileUseCase>()
    private val uploadAvatar = mockk<UploadAvatarUseCase>()
    private val processor = mockk<ProductImageProcessor>()

    private val me = UserProfile(
        id = "u1", storeId = "s1", fullName = "Nguyễn An", username = "an", phoneNumber = "0901234567",
        email = "an@shop.vn", role = UserRole.STAFF, status = "ACTIVE", permissions = setOf("pos.sell")
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "msg"
        coEvery { getCurrentUser() } returns AppResult.Success(me)
        coEvery { getStore() } returns AppResult.Success(
            Store(id = "s1", name = "Tạp hóa An", taxCode = null, businessType = null,
                taxFilingPeriod = "QUARTER", phone = null, email = null, address = null)
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = ProfileViewModel(context, getCurrentUser, getStore, updateProfile, uploadAvatar, processor)

    @Test
    fun `tai ho so va ten cua hang`() = runTest {
        val s = vm().uiState.value
        assertFalse(s.isLoading)
        assertEquals("Nguyễn An", s.profile?.fullName)
        assertEquals("Tạp hóa An", s.storeName)
        assertFalse(s.isEditing)
    }

    @Test
    fun `bam chinh sua dien san gia tri hien tai`() = runTest {
        val v = vm()
        v.onEvent(ProfileUiEvent.OnEditClick)
        val s = v.uiState.value
        assertTrue(s.isEditing)
        assertEquals("Nguyễn An", s.name)
        assertEquals("0901234567", s.phone)
        assertEquals("an@shop.vn", s.email)
        assertFalse(s.emailChanged)
    }

    @Test
    fun `huy chinh sua thoat che do sua khong goi may chu`() = runTest {
        val v = vm()
        v.onEvent(ProfileUiEvent.OnEditClick)
        v.onEvent(ProfileUiEvent.OnNameChanged("Ten khac"))
        v.onEvent(ProfileUiEvent.OnCancelEdit)
        assertFalse(v.uiState.value.isEditing)
        coVerify(exactly = 0) { updateProfile(any()) }
    }

    @Test
    fun `du lieu khong hop le bao loi tung o va khong goi may chu`() = runTest {
        val v = vm()
        v.onEvent(ProfileUiEvent.OnEditClick)
        v.onEvent(ProfileUiEvent.OnNameChanged("A"))
        v.onEvent(ProfileUiEvent.OnPhoneChanged("123"))
        v.onEvent(ProfileUiEvent.OnEmailChanged("khong-hop-le"))
        v.onEvent(ProfileUiEvent.OnSave)
        val s = v.uiState.value
        assertNotNull(s.nameError)
        assertNotNull(s.phoneError)
        assertNotNull(s.emailError)
        coVerify(exactly = 0) { updateProfile(any()) }
    }

    @Test
    fun `doi email ma thieu mat khau thi bao loi mat khau`() = runTest {
        val v = vm()
        v.onEvent(ProfileUiEvent.OnEditClick)
        v.onEvent(ProfileUiEvent.OnEmailChanged("moi@shop.vn"))
        assertTrue(v.uiState.value.emailChanged)
        v.onEvent(ProfileUiEvent.OnSave)
        assertNotNull(v.uiState.value.passwordError)
        coVerify(exactly = 0) { updateProfile(any()) }
    }

    @Test
    fun `chi sua ten va so dien thoai khong gui email`() = runTest {
        val sent = slot<UpdateProfileParams>()
        coEvery { updateProfile(capture(sent)) } returns AppResult.Success(me.copy(fullName = "An Mới"))
        val v = vm()
        v.onEvent(ProfileUiEvent.OnEditClick)
        v.onEvent(ProfileUiEvent.OnNameChanged(" An Mới "))
        v.onEvent(ProfileUiEvent.OnSave)
        assertEquals("An Mới", sent.captured.fullName)
        assertNull(sent.captured.email)
        assertNull(sent.captured.currentPassword)
        assertFalse(v.uiState.value.isEditing)
        assertEquals("An Mới", v.uiState.value.profile?.fullName)
    }

    @Test
    fun `doi email gui kem mat khau`() = runTest {
        val sent = slot<UpdateProfileParams>()
        coEvery { updateProfile(capture(sent)) } returns AppResult.Success(me.copy(email = "moi@shop.vn"))
        val v = vm()
        v.onEvent(ProfileUiEvent.OnEditClick)
        v.onEvent(ProfileUiEvent.OnEmailChanged("moi@shop.vn"))
        v.onEvent(ProfileUiEvent.OnPasswordChanged("Secret123"))
        v.onEvent(ProfileUiEvent.OnSave)
        assertEquals("moi@shop.vn", sent.captured.email)
        assertEquals("Secret123", sent.captured.currentPassword)
        assertEquals("moi@shop.vn", v.uiState.value.profile?.email)
    }

    @Test
    fun `sai mat khau hien loi o o mat khau va van o che do sua`() = runTest {
        coEvery { updateProfile(any()) } returns AppResult.Failure(
            AppError.Api(httpStatus = 401, code = "AUTH_INVALID_CREDENTIALS", message = "Sai mật khẩu")
        )
        val v = vm()
        v.onEvent(ProfileUiEvent.OnEditClick)
        v.onEvent(ProfileUiEvent.OnEmailChanged("moi@shop.vn"))
        v.onEvent(ProfileUiEvent.OnPasswordChanged("Sai"))
        v.onEvent(ProfileUiEvent.OnSave)
        val s = v.uiState.value
        assertTrue(s.isEditing)
        assertFalse(s.isSaving)
        assertEquals("Sai mật khẩu", s.passwordError)
    }

    @Test
    fun `email trung hien loi o o email`() = runTest {
        coEvery { updateProfile(any()) } returns AppResult.Failure(
            AppError.Api(httpStatus = 409, code = "EMAIL_ALREADY_USED", message = "Email đã được sử dụng")
        )
        val v = vm()
        v.onEvent(ProfileUiEvent.OnEditClick)
        v.onEvent(ProfileUiEvent.OnEmailChanged("trung@shop.vn"))
        v.onEvent(ProfileUiEvent.OnPasswordChanged("Secret123"))
        v.onEvent(ProfileUiEvent.OnSave)
        assertEquals("Email đã được sử dụng", v.uiState.value.emailError)
    }

    @Test
    fun `doi anh thanh cong cap nhat anh va giu quyen`() = runTest {
        val file = File.createTempFile("upload", ".jpg")
        val uri = mockk<Uri>()
        coEvery { processor.prepare(uri) } returns file
        coEvery { uploadAvatar(file) } returns AppResult.Success(me.copy(avatar = "https://x/a.webp", permissions = emptySet()))
        val v = vm()
        v.uiEffect.test {
            v.onEvent(ProfileUiEvent.OnPhotoPicked(uri))
            assertTrue(awaitItem() is ProfileUiEffect.ShowToast)
        }
        val s = v.uiState.value
        assertFalse(s.isUploadingPhoto)
        assertEquals("https://x/a.webp", s.profile?.avatar)
        assertEquals(setOf("pos.sell"), s.profile?.permissions)
        assertFalse(file.exists())
    }

    @Test
    fun `khong doc duoc anh thi bao loi va khong tai len`() = runTest {
        val uri = mockk<Uri>()
        coEvery { processor.prepare(uri) } returns null
        val v = vm()
        v.onEvent(ProfileUiEvent.OnPhotoPicked(uri))
        assertFalse(v.uiState.value.isUploadingPhoto)
        coVerify(exactly = 0) { uploadAvatar(any()) }
    }
}

package com.pos.tax.reconciliation.domain.usecase.tax

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.ExportedTaxFile
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxProfileUpdate
import com.pos.tax.reconciliation.domain.repository.TaxRepository
import com.pos.tax.reconciliation.ui.feature.tax.declaration
import com.pos.tax.reconciliation.ui.feature.tax.detail
import com.pos.tax.reconciliation.ui.feature.tax.profile
import com.pos.tax.reconciliation.ui.feature.tax.summary
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mỗi use case chỉ chuyển lời gọi sang repository và trả nguyên kết quả (thành công hoặc lỗi). */
class TaxUseCasesTest {

    private val repo = mockk<TaxRepository>()

    @Test
    fun `tong quan va ho so chuyen sang repository`() = runTest {
        coEvery { repo.summary(2026) } returns AppResult.Success(summary())
        coEvery { repo.profile(2026) } returns AppResult.Success(profile())
        assertEquals(2026, (GetTaxSummaryUseCase(repo)(2026) as AppResult.Success).data.taxYear)
        assertEquals(2026, (GetTaxProfileUseCase(repo)(2026) as AppResult.Success).data.taxYear)
    }

    @Test
    fun `luu ho so chuyen dung nam va noi dung`() = runTest {
        val update = TaxProfileUpdate(PitMethod.REVENUE_PERCENT, null, null, null, ProvisionalMode.NONE, false, false)
        coEvery { repo.saveProfile(2026, update) } returns AppResult.Success(profile())
        assertTrue(SaveTaxProfileUseCase(repo)(2026, update) is AppResult.Success)
        coVerify { repo.saveProfile(2026, update) }
    }

    @Test
    fun `danh sach va lap to khai chuyen nguyen ket qua`() = runTest {
        val filter = DeclarationFilter(2026)
        val spec = DeclarationSpecParams(2026, TaxPeriodType.QUARTER, 1)
        coEvery { repo.declarations(filter, null) } returns AppResult.Success(DeclarationPage(listOf(declaration()), null))
        coEvery { repo.previewDeclaration(spec, null) } returns AppResult.Success(detail(id = null, status = null))
        coEvery { repo.createDeclaration(spec, null) } returns AppResult.Success(DraftResult(detail(), created = true))
        assertEquals(1, (GetTaxDeclarationsUseCase(repo)(filter) as AppResult.Success).data.items.size)
        assertEquals(null, (PreviewTaxDeclarationUseCase(repo)(spec) as AppResult.Success).data.id)
        assertTrue((CreateTaxDeclarationUseCase(repo)(spec) as AppResult.Success).data.created)
    }

    @Test
    fun `loi cua repository duoc tra nguyen ven`() = runTest {
        val error = AppError.Api(422, "TAX_PROFILE_REQUIRED", "msg")
        coEvery { repo.createDeclaration(any(), any()) } returns AppResult.Failure(error)
        val res = CreateTaxDeclarationUseCase(repo)(DeclarationSpecParams(2026, TaxPeriodType.QUARTER, 1))
        assertEquals(error, (res as AppResult.Failure).error)
    }

    @Test
    fun `chot, bo sung, ghi nhan da nop, xuat va lay chi tiet chuyen dung tham so`() = runTest {
        coEvery { repo.declaration("d1") } returns AppResult.Success(detail())
        coEvery { repo.finalizeDeclaration("d1", "h") } returns AppResult.Success(detail(status = DeclarationStatus.FINALIZED))
        coEvery { repo.amendDeclaration("d1") } returns AppResult.Success(detail(id = "d2", amendment = 1))
        coEvery { repo.markSubmitted("d1", "t", "r") } returns AppResult.Success(detail(status = DeclarationStatus.SUBMITTED))
        coEvery { repo.exportDeclaration("d1", false) } returns AppResult.Success(ExportedTaxFile("a.xlsx", byteArrayOf(1)))
        assertEquals("d1", (GetTaxDeclarationUseCase(repo)("d1") as AppResult.Success).data.id)
        assertEquals(DeclarationStatus.FINALIZED, (FinalizeTaxDeclarationUseCase(repo)("d1", "h") as AppResult.Success).data.status)
        assertEquals("d2", (AmendTaxDeclarationUseCase(repo)("d1") as AppResult.Success).data.id)
        assertEquals(DeclarationStatus.SUBMITTED, (MarkTaxDeclarationSubmittedUseCase(repo)("d1", "t", "r") as AppResult.Success).data.status)
        assertEquals("a.xlsx", (ExportTaxDeclarationUseCase(repo)("d1", false) as AppResult.Success).data.fileName)
    }
}

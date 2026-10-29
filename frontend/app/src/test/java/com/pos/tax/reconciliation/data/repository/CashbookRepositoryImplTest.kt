package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.CashbookApiService
import com.pos.tax.reconciliation.data.remote.dto.cashbook.CashbookReportDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.CreateExpenseRequestDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.ExpenseAccountRefDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.ExpenseCategoryDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.ExpenseCategoryRefDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.ExpenseDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.UpdateExpenseCategoryRequestDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.VoidExpenseRequestDto
import com.pos.tax.reconciliation.domain.model.cashbook.CreateExpenseParams
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseFilter
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class CashbookRepositoryImplTest {

    private val api = mockk<CashbookApiService>()
    private val repo = CashbookRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private fun expenseDto(status: String = "ACTIVE") = ExpenseDto(
        id = "e1", expenseCode = "PC000001", type = "EXPENSE", status = status,
        category = ExpenseCategoryRefDto("c1", "Tiền điện", true),
        account = ExpenseAccountRefDto("a1", "Tiền mặt", "CASH"),
        amount = 1_500_000, expenseTime = "2026-10-28T02:00:00Z"
    )

    @Test
    fun `lap phieu gui dung id va payload, expense_time null thi khong gui`() = runTest {
        val body = slot<CreateExpenseRequestDto>()
        coEvery { api.createExpense(capture(body)) } returns ok(expenseDto())
        val res = repo.createExpense(CreateExpenseParams("id-1", "c1", "a1", 1_500_000, null, "EVN", null))
        assertTrue(res is AppResult.Success)
        assertEquals("id-1", body.captured.id)
        assertEquals(1_500_000L, body.captured.amount)
        assertEquals(null, body.captured.expenseTime)
        assertEquals("PC000001", (res as AppResult.Success).data.code)
    }

    @Test
    fun `loi 422 giu nguyen error code va details de man hinh quyet dinh`() = runTest {
        val json = """{"success":false,"data":null,"message":"Số dư không đủ","error":{"code":"ACCOUNT_BALANCE_INSUFFICIENT","details":{"required":5000001}}}"""
        coEvery { api.createExpense(any()) } returns Response.error(422, json.toResponseBody("application/json".toMediaType()))
        val res = repo.createExpense(CreateExpenseParams("id-1", "c1", "a1", 1, null, null, null))
        val error = (res as AppResult.Failure).error as AppError.Api
        assertEquals("ACCOUNT_BALANCE_INSUFFICIENT", error.code)
        assertEquals(422, error.httpStatus)
    }

    @Test
    fun `danh muc doc het cac trang`() = runTest {
        val c1 = ExpenseCategoryDto("1", "A", "EXPENSE", true, "ACTIVE")
        val c2 = ExpenseCategoryDto("2", "B", "EXPENSE", false, "ACTIVE")
        coEvery { api.categories("EXPENSE", "ACTIVE", any(), null) } returns ok(Page(listOf(c1), "next", 2))
        coEvery { api.categories("EXPENSE", "ACTIVE", any(), "next") } returns ok(Page(listOf(c2), null, 2))
        val res = repo.categories(ExpenseType.EXPENSE, ExpenseCategoryStatus.ACTIVE)
        assertEquals(listOf("1", "2"), (res as AppResult.Success).data.map { it.id })
    }

    @Test
    fun `sua danh muc chi gui truong da doi`() = runTest {
        val body = slot<UpdateExpenseCategoryRequestDto>()
        coEvery { api.updateCategory("c1", capture(body)) } returns ok(ExpenseCategoryDto("c1", "A", "EXPENSE", true, "INACTIVE"))
        repo.updateCategory("c1", status = ExpenseCategoryStatus.INACTIVE)
        assertEquals(null, body.captured.name)
        assertEquals(null, body.captured.isTaxDeductible)
        assertEquals("INACTIVE", body.captured.status)
    }

    @Test
    fun `danh sach phieu chuyen bo loc va cursor`() = runTest {
        coEvery { api.expenses(any(), any(), any(), any(), any(), any(), any(), any()) } returns ok(
            com.pos.tax.reconciliation.data.remote.dto.cashbook.ExpenseListDto(listOf(expenseDto()), null, "n", 5)
        )
        val res = repo.expenses(
            ExpenseFilter(type = ExpenseType.OTHER_INCOME, from = "2026-10-01", to = "2026-10-28", categoryId = "c", accountId = "a"),
            "cur"
        )
        coVerify { api.expenses("2026-10-01", "2026-10-28", "c", "a", "OTHER_INCOME", null, 50, "cur") }
        assertEquals("n", (res as AppResult.Success).data.nextCursor)
    }

    @Test
    fun `huy phieu gui ly do da cat khoang trang`() = runTest {
        val body = slot<VoidExpenseRequestDto>()
        coEvery { api.voidExpense("e1", capture(body)) } returns ok(expenseDto("VOIDED"))
        repo.voidExpense("e1", "  Nhập nhầm  ")
        assertEquals("Nhập nhầm", body.captured.reason)
    }

    @Test
    fun `bao cao chuyen nguyen cursor mo va tham so ky`() = runTest {
        coEvery { api.report(any(), any(), any(), any(), any()) } returns ok(
            CashbookReportDto(from = "2026-10-01", to = "2026-10-28")
        )
        repo.report("a1", "2026-10-01", "2026-10-28", "opaque-cursor")
        coVerify { api.report("2026-10-01", "2026-10-28", "a1", 50, "opaque-cursor") }
    }

    @Test
    fun `tai khoan de chon goi include_inactive theo yeu cau`() = runTest {
        coEvery { api.accountOptions(any()) } returns ok(emptyList())
        repo.accountOptions(true)
        coVerify { api.accountOptions(true) }
    }
}

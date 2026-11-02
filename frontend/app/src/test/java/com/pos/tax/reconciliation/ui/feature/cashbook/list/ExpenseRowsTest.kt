package com.pos.tax.reconciliation.ui.feature.cashbook.list

import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.feature.cashbook.expense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nhóm phiếu theo ngày giờ Việt Nam, vị trí trong thẻ chung và tổng ngày. */
class ExpenseRowsTest {

    // 2026-10-28 10:00 VN = 03:00Z; 2026-10-27 23:30 VN = 16:30Z; 2026-10-27 00:30 VN = 2026-10-26T17:30Z
    private fun e(id: String, time: String, amount: Long, type: ExpenseType = ExpenseType.EXPENSE, status: ExpenseStatus = ExpenseStatus.ACTIVE) =
        expense(id, "PC$id", type = type, amount = amount, time = time, status = status)

    @Test
    fun `nhom theo ngay VN, ngay qua nua dem UTC thuoc ngay hom sau`() {
        val rows = buildRows(
            listOf(e("1", "2026-10-28T03:00:00Z", 100), e("2", "2026-10-27T16:30:00Z", 200), e("3", "2026-10-26T17:30:00Z", 300)),
            hasMore = false
        )
        val days = rows.filterIsInstance<ListRow.Day>()
        // 16:30Z = 23:30 VN ngày 27; 17:30Z ngày 26 = 00:30 VN ngày 27 -> cùng nhóm với phiếu 2.
        assertEquals(listOf("d_2026-10-28", "d_2026-10-27"), days.map { it.key })
        assertEquals(2, rows.filterIsInstance<ListRow.Item>().count { it.expense.id in listOf("2", "3") })
    }

    @Test
    fun `vi tri trong the chung Only First Middle Last`() {
        val rows = buildRows(
            listOf(
                e("1", "2026-10-28T03:00:00Z", 1), e("2", "2026-10-28T02:00:00Z", 1), e("3", "2026-10-28T01:00:00Z", 1),
                e("4", "2026-10-27T03:00:00Z", 1)
            ),
            hasMore = false
        )
        val positions = rows.filterIsInstance<ListRow.Item>().map { it.position }
        assertEquals(listOf(GroupPosition.First, GroupPosition.Middle, GroupPosition.Last, GroupPosition.Only), positions)
    }

    @Test
    fun `tong ngay khong tinh phieu huy va tach chi thu`() {
        val rows = buildRows(
            listOf(
                e("1", "2026-10-28T03:00:00Z", 100_000),
                e("2", "2026-10-28T02:00:00Z", 300_000, ExpenseType.OTHER_INCOME),
                e("3", "2026-10-28T01:00:00Z", 50_000, status = ExpenseStatus.VOIDED)
            ),
            hasMore = false
        )
        assertEquals(DayTotals(100_000, 300_000), (rows.first() as ListRow.Day).totals)
    }

    @Test
    fun `nhom cuoi con trang sau thi khong hien tong, cac nhom truoc van co`() {
        val items = listOf(e("1", "2026-10-28T03:00:00Z", 10), e("2", "2026-10-27T03:00:00Z", 20))
        val days = buildRows(items, hasMore = true).filterIsInstance<ListRow.Day>()
        assertEquals(DayTotals(10, 0), days[0].totals)
        assertNull(days[1].totals)
        // Hết trang thì nhóm cuối có tổng.
        assertEquals(DayTotals(20, 0), buildRows(items, hasMore = false).filterIsInstance<ListRow.Day>()[1].totals)
    }

    @Test
    fun `ngay khong doc duoc gom vao mot nhom khoa on dinh`() {
        val rows = buildRows(listOf(e("1", "khong hop le", 5), e("2", "cung khong", 6)), hasMore = false)
        val days = rows.filterIsInstance<ListRow.Day>()
        assertEquals(listOf("d_none"), days.map { it.key })
        assertTrue(rows.size == 3)
    }

    @Test
    fun `danh sach rong khong co dong nao`() {
        assertTrue(buildRows(emptyList(), hasMore = true).isEmpty())
    }
}

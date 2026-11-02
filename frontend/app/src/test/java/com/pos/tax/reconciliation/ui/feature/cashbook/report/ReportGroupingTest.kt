package com.pos.tax.reconciliation.ui.feature.cashbook.report

import com.pos.tax.reconciliation.domain.model.cashbook.ReportLine
import com.pos.tax.reconciliation.ui.feature.cashbook.report.components.groupLinesByDay
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportGroupingTest {
    private fun line(id: String, at: String) = ReportLine(id, "a1", "QA", "EXPENSE", -1000, null, null, null, null, null, at)

    @Test
    fun `nhom theo ngay gio Viet Nam giu thu tu`() {
        // 17:30Z ngay 28 = 00:30 ngay 29 gio VN.
        val groups = groupLinesByDay(
            listOf(
                line("1", "2026-10-28T10:00:00Z"),
                line("2", "2026-10-28T16:59:00Z"),
                line("3", "2026-10-28T17:30:00Z"),
                line("4", "2026-10-29T05:00:00Z")
            )
        )
        assertEquals(2, groups.size)
        assertEquals(listOf("1", "2"), groups[0].lines.map { it.id })
        assertEquals(listOf("3", "4"), groups[1].lines.map { it.id })
    }

    @Test
    fun `danh sach rong khong co nhom`() = assertEquals(0, groupLinesByDay(emptyList()).size)
}

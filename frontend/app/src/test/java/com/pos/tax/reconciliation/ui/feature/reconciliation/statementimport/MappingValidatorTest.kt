package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport

import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules of the column form: header row 1..200, columns 1..40 (shown 1-based, sent 0-based), no duplicates, credit or amount. */
class MappingValidatorTest {

    private fun ok(
        header: String = "2", date: String = "1", description: String = "4", credit: String = "5", debit: String = "6",
        mode: MoneyMode = MoneyMode.CreditDebit, amount: String = "", balance: String = "", reference: String = ""
    ) = MappingDraft(header, date, description, credit, debit, amount, balance, reference, mode)

    @Test
    fun `credit and debit layout converts to zero based indexes`() {
        val v = MappingValidator.validate(ok(balance = "7", reference = "3"))
        assertTrue(v.valid)
        assertEquals(ColumnMapping(headerRow = 2, date = 0, description = 3, credit = 4, debit = 5, amount = null, balance = 6, reference = 2), v.mapping)
    }

    @Test
    fun `signed amount layout needs the amount column and ignores credit and debit`() {
        val v = MappingValidator.validate(ok(mode = MoneyMode.SignedAmount, amount = "5", credit = "9", debit = "9"))
        assertTrue(v.valid)
        assertEquals(4, v.mapping?.amount)
        assertNull(v.mapping?.credit)
        assertNull(v.mapping?.debit)
    }

    @Test
    fun `debit is optional`() {
        val v = MappingValidator.validate(ok(debit = ""))
        assertTrue(v.valid)
        assertNull(v.mapping?.debit)
    }

    @Test
    fun `missing credit or amount is required`() {
        assertEquals(MappingIssue.Required, MappingValidator.validate(ok(credit = "")).errors[MappingField.Credit])
        val signed = MappingValidator.validate(ok(mode = MoneyMode.SignedAmount, amount = ""))
        assertEquals(MappingIssue.Required, signed.errors[MappingField.Amount])
        assertNull(signed.errors[MappingField.Credit])
    }

    @Test
    fun `date and description are required`() {
        val v = MappingValidator.validate(ok(date = "", description = ""))
        assertEquals(MappingIssue.Required, v.errors[MappingField.Date])
        assertEquals(MappingIssue.Required, v.errors[MappingField.Description])
        assertNull(v.mapping)
    }

    @Test
    fun `header row must be 1 to 200`() {
        assertEquals(MappingIssue.OutOfRange, MappingValidator.validate(ok(header = "0")).errors[MappingField.HeaderRow])
        assertEquals(MappingIssue.OutOfRange, MappingValidator.validate(ok(header = "201")).errors[MappingField.HeaderRow])
        assertEquals(MappingIssue.Required, MappingValidator.validate(ok(header = "")).errors[MappingField.HeaderRow])
        assertTrue(MappingValidator.validate(ok(header = "1")).valid)
        assertTrue(MappingValidator.validate(ok(header = "200")).valid)
    }

    @Test
    fun `columns must be 1 to 40`() {
        assertEquals(MappingIssue.OutOfRange, MappingValidator.validate(ok(date = "0")).errors[MappingField.Date])
        assertEquals(MappingIssue.OutOfRange, MappingValidator.validate(ok(credit = "41")).errors[MappingField.Credit])
        assertEquals(MappingIssue.OutOfRange, MappingValidator.validate(ok(balance = "abc")).errors[MappingField.Balance])
        val edge = MappingValidator.validate(ok(credit = "40"))
        assertTrue(edge.valid)
        assertEquals(39, edge.mapping?.credit)
    }

    @Test
    fun `a column used twice flags every field that shares it`() {
        val v = MappingValidator.validate(ok(date = "1", description = "1"))
        assertEquals(MappingIssue.Duplicate, v.errors[MappingField.Date])
        assertEquals(MappingIssue.Duplicate, v.errors[MappingField.Description])
        assertNull(v.errors[MappingField.Credit])
        assertFalse(v.valid)
    }

    @Test
    fun `duplicate between money and optional columns is caught`() {
        val v = MappingValidator.validate(ok(credit = "5", debit = "5"))
        assertEquals(MappingIssue.Duplicate, v.errors[MappingField.Credit])
        assertEquals(MappingIssue.Duplicate, v.errors[MappingField.Debit])
    }

    @Test
    fun `fields of the unused layout do not count as duplicates`() {
        // amount is hidden in credit/debit mode, so reusing its text is harmless
        assertTrue(MappingValidator.validate(ok(amount = "1")).valid)
    }

    @Test
    fun `draft from a saved mapping shows one based numbers and picks the layout`() {
        val credit = MappingDraft.from(ColumnMapping(2, 0, 3, credit = 4, debit = 5, balance = 6))
        assertEquals("1", credit.date)
        assertEquals("4", credit.description)
        assertEquals("5", credit.credit)
        assertEquals("7", credit.balance)
        assertEquals(MoneyMode.CreditDebit, credit.mode)
        val signed = MappingDraft.from(ColumnMapping(1, 0, 1, amount = 2))
        assertEquals(MoneyMode.SignedAmount, signed.mode)
        assertEquals("3", signed.amount)
        assertEquals("", signed.credit)
    }

    @Test
    fun `round trip of a saved mapping gives the same mapping`() {
        val saved = ColumnMapping(3, 0, 2, credit = 4, debit = 5, balance = 6, reference = 1)
        assertEquals(saved, MappingValidator.validate(MappingDraft.from(saved)).mapping)
    }

    @Test
    fun `statement file names`() {
        assertTrue(MappingValidator.isStatementFileName("sao_ke.XLSX"))
        assertTrue(MappingValidator.isStatementFileName("a.xls"))
        assertTrue(MappingValidator.isStatementFileName("a.b.csv"))
        assertFalse(MappingValidator.isStatementFileName("a.pdf"))
        assertFalse(MappingValidator.isStatementFileName("csv"))
        assertFalse(MappingValidator.isStatementFileName(""))
    }
}

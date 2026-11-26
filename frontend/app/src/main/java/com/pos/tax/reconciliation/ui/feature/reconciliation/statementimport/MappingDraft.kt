package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport

import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementLimits

/** How the money of a statement line is laid out: two columns (credit, debit) or one signed column. */
enum class MoneyMode { CreditDebit, SignedAmount }

enum class MappingField { HeaderRow, Date, Description, Credit, Debit, Amount, Balance, Reference }

/** Required = left empty; OutOfRange = not a whole number in range; Duplicate = same column used by another field. */
enum class MappingIssue { Required, OutOfRange, Duplicate }

/**
 * What the user typed in the column form. Column numbers are 1-based (as in a spreadsheet) and kept as text so the
 * field can be empty while typing; the API takes 0-based indexes, see [MappingValidator].
 */
data class MappingDraft(
    val headerRow: String = "1",
    val date: String = "",
    val description: String = "",
    val credit: String = "",
    val debit: String = "",
    val amount: String = "",
    val balance: String = "",
    val reference: String = "",
    val mode: MoneyMode = MoneyMode.CreditDebit
) {
    fun with(field: MappingField, value: String): MappingDraft = when (field) {
        MappingField.HeaderRow -> copy(headerRow = value)
        MappingField.Date -> copy(date = value)
        MappingField.Description -> copy(description = value)
        MappingField.Credit -> copy(credit = value)
        MappingField.Debit -> copy(debit = value)
        MappingField.Amount -> copy(amount = value)
        MappingField.Balance -> copy(balance = value)
        MappingField.Reference -> copy(reference = value)
    }

    companion object {
        /** Fill the form from a saved (0-based) mapping. */
        fun from(mapping: ColumnMapping) = MappingDraft(
            headerRow = mapping.headerRow.toString(),
            date = (mapping.date + 1).toString(),
            description = (mapping.description + 1).toString(),
            credit = mapping.credit?.let { (it + 1).toString() }.orEmpty(),
            debit = mapping.debit?.let { (it + 1).toString() }.orEmpty(),
            amount = mapping.amount?.let { (it + 1).toString() }.orEmpty(),
            balance = mapping.balance?.let { (it + 1).toString() }.orEmpty(),
            reference = mapping.reference?.let { (it + 1).toString() }.orEmpty(),
            mode = if (mapping.credit == null && mapping.amount != null) MoneyMode.SignedAmount else MoneyMode.CreditDebit
        )
    }
}

/** [mapping] is the request body (0-based) when there is no error, otherwise null. */
data class MappingValidation(val errors: Map<MappingField, MappingIssue>, val mapping: ColumnMapping?) {
    val valid: Boolean get() = errors.isEmpty() && mapping != null
}

/** Pure validation of [MappingDraft] (header row 1..200, columns 1..40, no duplicates, credit or amount required). */
object MappingValidator {

    fun validate(draft: MappingDraft): MappingValidation {
        val errors = linkedMapOf<MappingField, MappingIssue>()

        val header = draft.headerRow.trim().toIntOrNull()
        when {
            draft.headerRow.isBlank() -> errors[MappingField.HeaderRow] = MappingIssue.Required
            header == null || header !in 1..StatementLimits.MAX_HEADER_ROW -> errors[MappingField.HeaderRow] = MappingIssue.OutOfRange
        }

        val creditDebit = draft.mode == MoneyMode.CreditDebit
        // Field, text, required. Fields of the unused money layout are ignored (not sent).
        val specs = buildList {
            add(Triple(MappingField.Date, draft.date, true))
            add(Triple(MappingField.Description, draft.description, true))
            if (creditDebit) {
                add(Triple(MappingField.Credit, draft.credit, true))
                add(Triple(MappingField.Debit, draft.debit, false))
            } else {
                add(Triple(MappingField.Amount, draft.amount, true))
            }
            add(Triple(MappingField.Balance, draft.balance, false))
            add(Triple(MappingField.Reference, draft.reference, false))
        }

        val columns = linkedMapOf<MappingField, Int>() // 0-based
        for ((field, text, required) in specs) {
            if (text.isBlank()) {
                if (required) errors[field] = MappingIssue.Required
                continue
            }
            val n = text.trim().toIntOrNull()
            if (n == null || n !in 1..StatementLimits.MAX_COLUMNS) errors[field] = MappingIssue.OutOfRange else columns[field] = n - 1
        }

        // A column may feed one field only; every field that shares a column is flagged.
        columns.entries.groupBy({ it.value }, { it.key }).values.filter { it.size > 1 }.flatten()
            .forEach { errors[it] = MappingIssue.Duplicate }

        if (errors.isNotEmpty() || header == null) return MappingValidation(errors, null)
        return MappingValidation(
            errors = emptyMap(),
            mapping = ColumnMapping(
                headerRow = header,
                date = columns.getValue(MappingField.Date),
                description = columns.getValue(MappingField.Description),
                credit = columns[MappingField.Credit],
                debit = columns[MappingField.Debit],
                amount = columns[MappingField.Amount],
                balance = columns[MappingField.Balance],
                reference = columns[MappingField.Reference]
            )
        )
    }

    /** True when [name] ends with a statement extension (.xlsx, .xls, .csv), case-insensitive. */
    fun isStatementFileName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in StatementLimits.EXTENSIONS
    }
}

package com.pos.tax.reconciliation.ui.feature.cashbook.list

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType

/** Nhãn loại phiếu: "Chi" hoặc "Thu khác". */
@Composable
fun expenseTypeLabel(type: ExpenseType): String =
    stringResource(if (type == ExpenseType.EXPENSE) R.string.m9_type_expense else R.string.m9_type_income)

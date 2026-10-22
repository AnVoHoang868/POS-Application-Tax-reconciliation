package com.pos.tax.reconciliation.ui.feature.imports

/** Giới hạn nhập liệu khớp máy chủ (schemas.py của import_receipts). */
const val IMPORT_NOTE_MAX_LENGTH = 1000
const val IMPORT_CANCEL_REASON_MAX_LENGTH = 500
const val IMPORT_BATCH_CODE_MAX_LENGTH = 100
const val IMPORT_MAX_LINES = 200

/** Số chữ số tối đa ô tiền (đơn giá tối đa 999.999.999.999). */
const val IMPORT_MONEY_MAX_DIGITS = 12

/** Số lượng: tối đa 1 tỷ, 3 chữ số thập phân. */
const val IMPORT_QUANTITY_MAX_INT_DIGITS = 10
const val IMPORT_QUANTITY_MAX_DECIMALS = 3

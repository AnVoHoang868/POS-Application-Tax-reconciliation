package com.pos.tax.reconciliation.core.util

import javax.inject.Inject
import javax.inject.Singleton

/** Đồng hồ hệ thống; lớp mở để unit test thay bằng đồng hồ giả. */
@Singleton
open class AppClock @Inject constructor() {
    open fun nowMillis(): Long = System.currentTimeMillis()
}

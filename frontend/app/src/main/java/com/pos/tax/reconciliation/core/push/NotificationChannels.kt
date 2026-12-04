package com.pos.tax.reconciliation.core.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.pos.tax.reconciliation.R

/** Kênh thông báo mặc định (Android 8+). Id phải khớp meta-data `default_notification_channel_id` trong manifest. */
object NotificationChannels {
    const val DEFAULT = "postax_default"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            DEFAULT, context.getString(R.string.push_channel_name), NotificationManager.IMPORTANCE_HIGH
        ).apply { description = context.getString(R.string.push_channel_desc) }
        manager.createNotificationChannel(channel)
    }
}

package com.pos.tax.reconciliation.data.local.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.uiDataStore by preferencesDataStore(name = "pos_ui_prefs")

/**
 * Lựa chọn giao diện của người dùng trên máy này. Chưa chọn (null) thì theo cài đặt hệ thống;
 * giữ nguyên khi đăng xuất vì là sở thích của thiết bị, không phải của phiên đăng nhập.
 */
@Singleton
class ThemePreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val keyDarkMode = booleanPreferencesKey("dark_mode")

    /** true = luôn tối, false = luôn sáng, null = theo hệ thống. */
    val darkModeFlow: Flow<Boolean?> = context.uiDataStore.data.map { it[keyDarkMode] }

    suspend fun setDarkMode(enabled: Boolean) {
        context.uiDataStore.edit { it[keyDarkMode] = enabled }
    }
}

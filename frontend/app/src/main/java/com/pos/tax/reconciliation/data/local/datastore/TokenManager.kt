package com.pos.tax.reconciliation.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pos_user_prefs")

/** Lưu phiên đăng nhập. Không có refresh token (token 24 giờ, hết hạn thì đăng nhập lại). */
@Singleton
class TokenManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private val KEY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        private val KEY_USER_ROLE = stringPreferencesKey("user_role")
        private val KEY_STORE_ID = stringPreferencesKey("store_id")
        private val KEY_USER_ID = stringPreferencesKey("user_id")
        private val KEY_DEVICE_ID = stringPreferencesKey("device_id")
        private val KEY_CATALOG_SYNC = stringPreferencesKey("catalog_last_sync")
    }

    val accessTokenFlow: Flow<String?> = context.dataStore.data.map { it[KEY_ACCESS_TOKEN] }

    /** (token, userId) của phiên hiện tại, phát cùng lúc từ một lần đọc nên không bị lệch nhau. */
    val sessionFlow: Flow<Pair<String?, String?>> =
        context.dataStore.data.map { it[KEY_ACCESS_TOKEN] to it[KEY_USER_ID] }.distinctUntilChanged()

    val userRoleFlow: Flow<String?> = context.dataStore.data.map { it[KEY_USER_ROLE] }

    suspend fun getAccessToken(): String? = accessTokenFlow.firstOrNull()

    suspend fun getStoreId(): String? = context.dataStore.data.firstOrNull()?.get(KEY_STORE_ID)

    /** Mốc đồng bộ danh mục dạng "storeId|serverTime"; gắn cửa hàng để không dùng nhầm khi đổi tài khoản. */
    suspend fun getCatalogLastSync(): String? = context.dataStore.data.firstOrNull()?.get(KEY_CATALOG_SYNC)

    suspend fun saveCatalogLastSync(value: String) {
        context.dataStore.edit { it[KEY_CATALOG_SYNC] = value }
    }

    suspend fun clearCatalogLastSync() {
        context.dataStore.edit { it.remove(KEY_CATALOG_SYNC) }
    }

    suspend fun getUserId(): String? = context.dataStore.data.firstOrNull()?.get(KEY_USER_ID)

    /** Mã thiết bị ổn định, sinh một lần và giữ qua các lần đăng xuất. */
    suspend fun getDeviceId(): String {
        context.dataStore.data.firstOrNull()?.get(KEY_DEVICE_ID)?.let { return it }
        val id = UUID.randomUUID().toString()
        context.dataStore.edit { prefs ->
            if (prefs[KEY_DEVICE_ID] == null) prefs[KEY_DEVICE_ID] = id
        }
        return context.dataStore.data.firstOrNull()?.get(KEY_DEVICE_ID) ?: id
    }

    suspend fun saveSession(
        accessToken: String,
        role: String,
        storeId: String,
        userId: String
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ACCESS_TOKEN] = accessToken
            prefs[KEY_USER_ROLE] = role
            prefs[KEY_STORE_ID] = storeId
            prefs[KEY_USER_ID] = userId
        }
    }

    suspend fun clearSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(KEY_ACCESS_TOKEN)
            prefs.remove(KEY_USER_ROLE)
            prefs.remove(KEY_STORE_ID)
            prefs.remove(KEY_USER_ID)
            prefs.remove(KEY_CATALOG_SYNC)
        }
    }
}

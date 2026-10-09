package com.pos.tax.reconciliation.ui.theme

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.data.local.datastore.ThemePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/** Giữ lựa chọn sáng/tối cho toàn ứng dụng (đọc ở MainActivity). */
@HiltViewModel
class ThemeViewModel @Inject constructor(
    preferences: ThemePreferences
) : ViewModel() {

    /** true = tối, false = sáng, null = theo hệ thống. Đọc sẵn giá trị đầu để không nháy sai giao diện lúc mở app. */
    val darkMode: StateFlow<Boolean?> = preferences.darkModeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = runBlocking { preferences.darkModeFlow.firstOrNull() }
    )
}

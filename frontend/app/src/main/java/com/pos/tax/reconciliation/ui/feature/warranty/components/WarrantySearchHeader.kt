package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar

/** Trạng thái và hành động của ô tìm (hoisted từ ViewModel). */
data class WarrantySearchBarState(
    val query: String,
    val errorText: String?,
    val canSearch: Boolean,
    val isSearching: Boolean,
    val counterText: String?,
    val showTip: Boolean,
    val hasCamera: Boolean
)

/**
 * Hero có ô tìm đè lên mép dưới + nút Tìm. Tìm khi bấm Tìm hoặc phím Tìm (không tìm theo từng phím); nút Tìm mờ
 * khi ô rỗng. Font >= 130%: nút Tìm xuống dưới ô. Chạm ô đã có chữ thì chọn toàn bộ.
 */
@Composable
fun WarrantySearchHeader(
    title: String,
    subtitle: String,
    state: WarrantySearchBarState,
    focusRequester: FocusRequester,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stacked = LocalDensity.current.fontScale >= 1.3f
    Column(modifier) {
        AppHero { AppHeroTopBar(title = title, subtitle = subtitle, onBack = onBack, bottomPadding = 44.dp) }
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val pull = 30.dp.roundToPx()
                    layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) { placeable.placeRelative(0, -pull) }
                },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (stacked) {
                SearchField(state, focusRequester, onQueryChange, onSearch, onClear, onScan, Modifier.fillMaxWidth())
                SearchButton(state, onSearch, Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    SearchField(state, focusRequester, onQueryChange, onSearch, onClear, onScan, Modifier.weight(1f))
                    SearchButton(state, onSearch, Modifier)
                }
            }
            SearchMessages(state)
        }
    }
}

@Composable
private fun SearchButton(state: WarrantySearchBarState, onSearch: () -> Unit, modifier: Modifier) {
    val cd = stringResource(R.string.m6_search_btn_cd)
    val focusManager = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Button(
        // Như phím Tìm của bàn phím: ẩn bàn phím và bỏ focus để kết quả không bị che.
        onClick = { focusManager.clearFocus(); keyboard?.hide(); onSearch() },
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            disabledContainerColor = MaterialTheme.colorScheme.surface,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        enabled = state.canSearch,
        modifier = modifier.heightIn(min = 48.dp).widthIn(min = 64.dp).semantics { contentDescription = cd }
    ) {
        if (state.isSearching) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        } else {
            Text(stringResource(R.string.m6_search_btn), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SearchField(
    state: WarrantySearchBarState,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onScan: () -> Unit,
    modifier: Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    var field by remember { mutableStateOf(TextFieldValue(state.query)) }
    // Đồng bộ khi ViewModel đổi chữ (quét, xóa, khôi phục, lọc ký tự cấm); không ghi state trong composition. Gõ bình
    // thường (field.text == query) thì giữ nguyên vùng chọn/con trỏ để bộ gõ (Telex) không nhảy con trỏ.
    LaunchedEffect(state.query) {
        if (field.text != state.query) field = TextFieldValue(state.query, TextRange(state.query.length))
    }
    val hasError = state.errorText != null
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surface,
            shadowElevation = 4.dp,
            border = BorderStroke(if (hasError) 2.dp else 1.dp, if (hasError) scheme.error else scheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp, end = 4.dp)) {
                Icon(Icons.Default.Search, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (field.text.isEmpty()) {
                        Text(
                            stringResource(R.string.m6_search_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = field,
                        onValueChange = { new ->
                            field = new
                            if (new.text != state.query) onQueryChange(new.text)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Search
                        ),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus(); onSearch() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            // Enter cứng (máy quét Bluetooth, bàn phím ngoài) thực hiện Tìm, không để sự kiện lọt ra ngoài làm thoát màn.
                            .onPreviewKeyEvent { e ->
                                if (e.key == Key.Enter || e.key == Key.NumPadEnter) {
                                    if (e.type == KeyEventType.KeyUp) { focusManager.clearFocus(); onSearch() }
                                    true
                                } else false
                            }
                            .onFocusChanged { if (it.isFocused && field.text.isNotEmpty()) field = field.copy(selection = TextRange(0, field.text.length)) }
                    )
                }
                if (state.query.isNotEmpty()) {
                    val clearCd = stringResource(R.string.m6_search_clear_cd)
                    IconButton(onClick = onClear, modifier = Modifier.size(48.dp).semantics { contentDescription = clearCd }) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
                if (state.hasCamera) {
                    val scanCd = stringResource(R.string.m6_scan_cd)
                    IconButton(onClick = onScan, modifier = Modifier.size(48.dp).semantics { contentDescription = scanCd }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchMessages(state: WarrantySearchBarState) {
    val scheme = MaterialTheme.colorScheme
    state.errorText?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.error, modifier = Modifier.padding(horizontal = 6.dp))
    }
    state.counterText?.let {
        Text(it, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
    }
    if (state.showTip && state.errorText == null && androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.3f && androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 700) {
        Text(
            stringResource(R.string.m6_search_tip),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}

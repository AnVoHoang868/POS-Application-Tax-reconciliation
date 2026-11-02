package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.pos.tax.reconciliation.ui.theme.PosElevation
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.readableDisabledContent

/** Kích thước riêng của ô tìm (không phải khoảng cách bố cục nên không thuộc PosSpacing). */
private object SearchDims {
    val heroBottom = 36.dp

    /** Phần ô tìm đè lên mép hero. */
    val overlap = 30.dp
    val field = 56.dp
    val touch = 48.dp
    val button = 40.dp
    val buttonMinWidth = 64.dp
    val spinner = 18.dp
    val spinnerStroke = 2.dp
    val iconSmall = 20.dp
    val iconScan = 24.dp
    val borderNormal = 1.dp
    val borderError = 2.dp
}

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

/** Các callback của ô tìm, gom lại để không truyền nhiều tham số rời. */
data class SearchFieldCallbacks(
    val onQueryChange: (String) -> Unit,
    val onSearch: () -> Unit,
    val onClear: () -> Unit,
    val onScan: () -> Unit,
    val onFocusChange: (Boolean) -> Unit
)

/**
 * Hero (không phụ đề) có ô tìm đè lên mép dưới; nút Tìm nằm trọn trong ô (ngoài cùng bên phải). Tìm khi bấm Tìm hoặc
 * phím Tìm (không tìm theo từng phím); nút Tìm mờ nhưng vẫn đọc được khi ô rỗng, và KHÔNG bị khóa khi đang tải
 * (AC-M6-64). Font >= 130%: nút Tìm rộng đầy hàng dưới ô. Chạm ô đã có chữ thì chọn toàn bộ. Gợi ý chỉ hiện khi
 * ô đang có tiêu điểm và rỗng.
 */
@Composable
fun WarrantySearchHeader(
    title: String,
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
    var focused by remember { mutableStateOf(false) }
    val callbacks = SearchFieldCallbacks(onQueryChange, onSearch, onClear, onScan) { focused = it }
    Column(modifier) {
        AppHero { AppHeroTopBar(title = title, onBack = onBack, bottomPadding = SearchDims.heroBottom) }
        Column(
            Modifier
                .padding(horizontal = PosSpacing.l)
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val pull = SearchDims.overlap.roundToPx()
                    layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) { placeable.placeRelative(0, -pull) }
                },
            verticalArrangement = Arrangement.spacedBy(PosSpacing.s)
        ) {
            if (stacked) {
                SearchField(state, focusRequester, callbacks, trailing = null)
                SearchButton(state, onSearch, Modifier.fillMaxWidth())
            } else {
                SearchField(state, focusRequester, callbacks, trailing = { SearchButton(state, onSearch, Modifier) })
            }
            SearchMessages(state, focused)
        }
    }
}

@Composable
private fun SearchButton(state: WarrantySearchBarState, onSearch: () -> Unit, modifier: Modifier) {
    val cd = stringResource(R.string.m6_search_btn_cd)
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Button(
        // Như phím Tìm của bàn phím: ẩn bàn phím và bỏ focus để kết quả không bị che.
        onClick = { focusManager.clearFocus(); keyboard?.hide(); onSearch() },
        shape = RoundedCornerShape(PosRadius.tile),
        // Vô hiệu khi ô rỗng: nền xám nhạt, chữ đã kiểm tương phản >= 4,5 (readableDisabledContent).
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = readableDisabledContent()
        ),
        enabled = state.canSearch,
        modifier = modifier.heightIn(min = SearchDims.button).widthIn(min = SearchDims.buttonMinWidth).semantics { contentDescription = cd }
    ) {
        if (state.isSearching) {
            CircularProgressIndicator(Modifier.size(SearchDims.spinner), strokeWidth = SearchDims.spinnerStroke, color = LocalContentColor.current)
        } else {
            Text(stringResource(R.string.m6_search_btn), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SearchField(
    state: WarrantySearchBarState,
    focusRequester: FocusRequester,
    callbacks: SearchFieldCallbacks,
    trailing: (@Composable () -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    val hasError = state.errorText != null
    Surface(
        shape = RoundedCornerShape(PosRadius.field),
        color = scheme.surface,
        shadowElevation = PosElevation.raised,
        border = BorderStroke(
            if (hasError) SearchDims.borderError else SearchDims.borderNormal,
            if (hasError) scheme.error else scheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = SearchDims.field)
    ) {
        // Font lớn: đệm dọc để hint 2 dòng không sát mép (ô cao theo nội dung); font thường giữ nguyên 56dp.
        val vPad = if (LocalDensity.current.fontScale >= 1.3f) PosSpacing.m else 0.dp
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = PosSpacing.l, end = PosSpacing.xs, top = vPad, bottom = vPad)
        ) {
            SearchTextInput(state, focusRequester, callbacks, Modifier.weight(1f).padding(end = PosSpacing.s))
            SearchFieldActions(state, callbacks)
            trailing?.invoke()
        }
    }
}

/** Ô nhập: placeholder, đồng bộ với ViewModel, Enter cứng = Tìm, chạm thì chọn toàn bộ chữ. */
@Composable
private fun SearchTextInput(
    state: WarrantySearchBarState,
    focusRequester: FocusRequester,
    callbacks: SearchFieldCallbacks,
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
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        if (field.text.isEmpty()) {
            // Hai dòng tối đa: nhãn dài không bị cắt "…" ở 360dp khi ô chứa cả QR và nút Tìm.
            Text(
                stringResource(R.string.m6_search_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = field,
            onValueChange = { new ->
                field = new
                if (new.text != state.query) callbacks.onQueryChange(new.text)
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus(); callbacks.onSearch() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                // Enter cứng (máy quét Bluetooth, bàn phím ngoài) thực hiện Tìm, không để sự kiện lọt ra ngoài làm thoát màn.
                .onPreviewKeyEvent { e ->
                    if (e.key == Key.Enter || e.key == Key.NumPadEnter) {
                        if (e.type == KeyEventType.KeyUp) { focusManager.clearFocus(); callbacks.onSearch() }
                        true
                    } else false
                }
                .onFocusChanged {
                    callbacks.onFocusChange(it.isFocused)
                    if (it.isFocused && field.text.isNotEmpty()) field = field.copy(selection = TextRange(0, field.text.length))
                }
        )
    }
}

/** Nút Xóa (khi có chữ) và Quét (khi có camera), mỗi nút vùng chạm 48dp. */
@Composable
private fun SearchFieldActions(state: WarrantySearchBarState, callbacks: SearchFieldCallbacks) {
    if (state.query.isNotEmpty()) {
        val clearCd = stringResource(R.string.m6_search_clear_cd)
        IconButton(onClick = callbacks.onClear, modifier = Modifier.size(SearchDims.touch).semantics { contentDescription = clearCd }) {
            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(SearchDims.iconSmall))
        }
    }
    if (state.hasCamera) {
        val scanCd = stringResource(R.string.m6_scan_cd)
        IconButton(onClick = callbacks.onScan, modifier = Modifier.size(SearchDims.touch).semantics { contentDescription = scanCd }) {
            Icon(
                Icons.Default.QrCodeScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SearchDims.iconScan)
            )
        }
    }
}

@Composable
private fun SearchMessages(state: WarrantySearchBarState, focused: Boolean) {
    val scheme = MaterialTheme.colorScheme
    state.errorText?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.error, modifier = Modifier.padding(horizontal = PosSpacing.s))
    }
    state.counterText?.let {
        Text(it, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = PosSpacing.s))
    }
    // Gợi ý dài chỉ hiện khi ô có tiêu điểm và rỗng; lỗi thì thay gợi ý; ẩn khi font lớn hoặc màn thấp.
    val roomy = LocalDensity.current.fontScale < 1.3f && LocalConfiguration.current.screenHeightDp >= 700
    if (focused && state.showTip && state.errorText == null && roomy) {
        Text(
            stringResource(R.string.m6_search_tip),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = PosSpacing.s)
        )
    }
}

package com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Một bước hướng dẫn: tiêu đề, nội dung, "bạn sẽ thấy", và dữ liệu cho hình minh họa. */
private data class GuideStep(
    @StringRes val title: Int,
    @StringRes val body: Int,
    @StringRes val see: Int,
    @StringRes val highlight: Int,
    val lines: Int,
    val highlightIndex: Int
)

private val GUIDE_STEPS = listOf(
    GuideStep(R.string.m11_guide_s1_title, R.string.m11_guide_s1_body, R.string.m11_guide_s1_see, R.string.m11_guide_s1_hl, 5, 3),
    GuideStep(R.string.m11_guide_s2_title, R.string.m11_guide_s2_body, R.string.m11_guide_s2_see, R.string.m11_guide_s2_hl, 3, 2),
    GuideStep(R.string.m11_guide_s3_title, R.string.m11_guide_s3_body, R.string.m11_guide_s3_see, R.string.m11_guide_s3_hl, 5, 1),
    GuideStep(R.string.m11_guide_s4_title, R.string.m11_guide_s4_body, R.string.m11_guide_s4_see, R.string.m11_guide_s4_hl, 4, 2),
    GuideStep(R.string.m11_guide_s5_title, R.string.m11_guide_s5_body, R.string.m11_guide_s5_see, R.string.m11_guide_s5_hl, 3, 2)
)

/** Số bước của hướng dẫn (dùng cho test). */
const val SEPAY_GUIDE_STEP_COUNT = 5

/**
 * Hướng dẫn đăng ký SePay và lấy khóa (môi trường thử nghiệm). Chỉ là nội dung tĩnh: trạng thái mở thẻ giữ tại chỗ,
 * không gọi API và không đụng ViewModel. Mở trang SePay do màn cha xử lý qua [onOpenSepay].
 */
@Composable
fun SepayGuide(canOpenSepay: Boolean, onOpenSepay: () -> Unit, modifier: Modifier = Modifier) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var openStep by rememberSaveable { mutableIntStateOf(0) }
    if (collapsed) {
        TextButton(
            onClick = { collapsed = false },
            modifier = modifier.heightIn(min = PosSize.touch).testTag("sepay_guide_show")
        ) { Text(stringResource(R.string.m11_guide_show)) }
        return
    }
    AppSectionCard(
        title = stringResource(R.string.m11_guide_title), icon = Icons.Default.MenuBook,
        modifier = modifier.testTag("sepay_guide"), tonal = true
    ) {
        TaxAlertCard(ChipTone.Info, Icons.Default.Info, stringResource(R.string.m11_guide_sandbox_note))
        GUIDE_STEPS.forEachIndexed { index, step ->
            GuideStepRow(
                number = index + 1, step = step, expanded = openStep == index,
                onToggle = { openStep = if (openStep == index) -1 else index },
                canOpenSepay = canOpenSepay, onOpenSepay = onOpenSepay
            )
        }
        AppOutlinedButton(
            text = stringResource(R.string.m11_guide_skip),
            onClick = { collapsed = true },
            modifier = Modifier.fillMaxWidth().testTag("sepay_guide_skip")
        )
    }
}

@Composable
private fun GuideStepRow(
    number: Int,
    step: GuideStep,
    expanded: Boolean,
    onToggle: () -> Unit,
    canOpenSepay: Boolean,
    onOpenSepay: () -> Unit
) {
    Column(Modifier.fillMaxWidth().testTag("sepay_guide_step_$number")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).clickable(onClick = onToggle)
        ) {
            Text(
                stringResource(R.string.m11_guide_step_counter, number, SEPAY_GUIDE_STEP_COUNT),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
            )
            Text(
                stringResource(step.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = Modifier.padding(bottom = PosSpacing.m)) {
                Text(stringResource(step.body), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.m11_guide_see_label) + ": " + stringResource(step.see),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (number == 4) {
                    TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_guide_s4_warn_tab))
                    TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_guide_s4_warn_refresh))
                }
                if (number == SEPAY_GUIDE_STEP_COUNT) {
                    Text(
                        stringResource(R.string.m11_guide_s5_after),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val photo = when (number) {
                    3 -> R.drawable.sepay_guide_menu
                    4 -> R.drawable.sepay_guide_api
                    else -> null
                }
                if (photo != null) {
                    // Ảnh chụp thật trang SePay (đã cắt, che client_id, khoanh vùng cần bấm). Chữ giải thích nằm ở trên.
                    Image(
                        painter = painterResource(photo),
                        contentDescription = stringResource(step.title),
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(PosRadius.tile)).testTag("sepay_guide_photo_$number")
                    )
                    Text(
                        stringResource(R.string.m11_guide_photo_source),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    GuideIllustration(step.lines, step.highlightIndex, stringResource(step.highlight))
                }
                if (number == 1 && canOpenSepay) {
                    AppOutlinedButton(
                        text = stringResource(R.string.m11_guide_open_sepay),
                        onClick = onOpenSepay,
                        modifier = Modifier.fillMaxWidth().testTag("sepay_guide_open")
                    )
                }
            }
        }
    }
}

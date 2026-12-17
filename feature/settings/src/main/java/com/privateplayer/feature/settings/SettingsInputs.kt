package com.privateplayer.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import kotlin.math.roundToInt

private val INTEGER_PATTERN = Regex("^[0-9]+$")
private val DECIMAL_PATTERN = Regex("^[0-9]+(?:\\.[0-9]{1,2})?$")

/** 输入只接受有限数字及指定范围，避免被数据层静默截断。 */
internal fun parseSettingNumber(raw: String, minimum: Double, maximum: Double, integerOnly: Boolean): Double? {
    val text = raw.trim().replace(',', '.')
    val pattern = if (integerOnly) INTEGER_PATTERN else DECIMAL_PATTERN
    if (!pattern.matches(text)) return null
    val number = text.toDoubleOrNull() ?: return null
    return number.takeIf { it.isFinite() && it >= minimum && it <= maximum }
}

/** 一次数值编辑的处置结果。 */
internal sealed interface NumericEdit {
    /** 合法且与已保存值不同：需要写入。 */
    data class Commit(val value: Double) : NumericEdit

    /** 非法输入：不写入，由界面提示并恢复。 */
    data object Reject : NumericEdit

    /** 与已保存值或上次写入值相同：无需写入。 */
    data object Unchanged : NumericEdit
}

/**
 * 依据输入文本、仓库中的已保存值与本次会话上次写入值决定处置方式。
 *
 * - 非法输入一律拒绝，不落库；
 * - 与已保存值或上次写入值相同不再重复写；
 * - 其余情况提交新值。
 */
internal fun resolveNumericEdit(
    text: String,
    savedValue: Double?,
    lastWrittenValue: Double?,
    minimum: Double,
    maximum: Double,
    integerOnly: Boolean,
): NumericEdit {
    val parsed = parseSettingNumber(text, minimum, maximum, integerOnly) ?: return NumericEdit.Reject
    if (parsed == savedValue || parsed == lastWrittenValue) return NumericEdit.Unchanged
    return NumericEdit.Commit(parsed)
}

/** 倍速展示：去掉无意义的小数尾零（1.0 → 1，0.50 → 0.5），最多保留两位小数。 */
internal fun formatSpeedValue(speed: Float): String {
    val hundredths = (speed * 100f).roundToInt()
    val whole = hundredths / 100
    val fraction = hundredths % 100
    return when {
        fraction == 0 -> whole.toString()
        fraction % 10 == 0 -> "$whole.${fraction / 10}"
        fraction < 10 -> "$whole.0$fraction"
        else -> "$whole.$fraction"
    }
}

/**
 * 预设档位设置行：标题与当前值并排，下方用 FilterChip 提供常用档位。
 *
 * 点击档位直接提交该值，不再弹出键盘输入；当前值不在预设档位时仍如实显示在右侧。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> PresetChipsSettingRow(
    title: String,
    value: T,
    presets: List<T>,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val contentAlpha = if (enabled) 1f else 0.38f
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = label(value),
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = if (enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
                },
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            presets.forEach { preset ->
                FilterChip(
                    selected = preset == value,
                    onClick = { if (preset != value) onSelect(preset) },
                    enabled = enabled,
                    label = {
                        Text(
                            text = label(preset),
                            style = MaterialTheme.typography.labelLarge.tabular(),
                        )
                    },
                )
            }
        }
    }
}

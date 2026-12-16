package com.privateplayer.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.privateplayer.core.design.R as DesignR
import com.privateplayer.core.design.components.SettingValueRow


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

/**
 * 数值设置行（F-26）：紧凑行（标题 + 当前值 + 单位，56–64dp），点击打开编辑对话框。
 *
 * 保存语义与 F-37 一致：对话框内键盘完成或确认时写入合法值；非法值不写入并提示范围；
 * 范围提示仅在聚焦或出错时显示（F-29）；取消/关闭对话框不写入。
 */
@Composable
internal fun NumericSettingRow(
    title: String,
    initialValue: String,
    unit: String,
    minimum: Double,
    maximum: Double,
    rangeLabel: String,
    integerOnly: Boolean,
    enabled: Boolean = true,
    onCommit: (Double) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    val currentInitial by rememberUpdatedState(initialValue)
    val currentOnCommit by rememberUpdatedState(onCommit)
    val savedValue = remember(currentInitial, minimum, maximum, integerOnly) {
        parseSettingNumber(currentInitial, minimum, maximum, integerOnly)
    }

    /** 写入合法值；只与已落库的 savedValue 比较去重，避免异步落盘失败后无法重试同一目标值。 */
    fun commit(value: Double) {
        if (value == savedValue) return
        currentOnCommit(value)
    }

    val displayValue = if (unit == "×" || unit == "%") "$initialValue$unit" else "$initialValue $unit"
    SettingValueRow(
        title = title,
        value = displayValue,
        icon = Icons.Outlined.Edit,
        actionLabel = stringResource(R.string.settings_numeric_edit_value, title),
        enabled = enabled,
        onClick = { editing = true },
    )

    if (editing && enabled) {
        NumericEditDialog(
            title = title,
            initialValue = initialValue,
            unit = unit,
            minimum = minimum,
            maximum = maximum,
            rangeLabel = rangeLabel,
            integerOnly = integerOnly,
            savedValue = savedValue,
            lastCommitted = null,
            onCommit = ::commit,
            onDismiss = { editing = false },
        )
    }
}

/**
 * 数值编辑对话框：预填当前值并全选；范围提示仅在聚焦或出错时显示（F-29）。
 * 键盘完成或确认写入合法值；非法值不写入并提示；取消/关闭不写入。
 */
@Composable
private fun NumericEditDialog(
    title: String,
    initialValue: String,
    unit: String,
    minimum: Double,
    maximum: Double,
    rangeLabel: String,
    integerOnly: Boolean,
    savedValue: Double?,
    lastCommitted: Double?,
    onCommit: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(initialValue, TextRange(0, initialValue.length)))
    }
    var focused by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var focusRequested by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val rangeHint = stringResource(R.string.settings_numeric_range_hint, rangeLabel)
    val invalidInputText = stringResource(R.string.settings_numeric_invalid_input, rangeLabel)

    fun tryCommit(): Boolean {
        return when (val edit = resolveNumericEdit(fieldValue.text, savedValue, lastCommitted, minimum, maximum, integerOnly)) {
            is NumericEdit.Commit -> { onCommit(edit.value); true }
            is NumericEdit.Unchanged -> true
            is NumericEdit.Reject -> { errorText = invalidInputText; false }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_numeric_edit_value, title)) },
        text = {
            OutlinedTextField(
                value = fieldValue,
                onValueChange = { fieldValue = it; errorText = null },
                label = { Text(title) },
                suffix = { Text(unit) },
                singleLine = true,
                isError = errorText != null,
                supportingText = if (focused || errorText != null) {
                    {
                        Text(
                            text = errorText ?: rangeHint,
                            color = if (errorText != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                } else null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (integerOnly) KeyboardType.Number else KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (tryCommit()) onDismiss() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onGloballyPositioned {
                        // 对话框窗口可聚焦后再请求焦点，避免 LaunchedEffect 早于窗口就绪。
                        if (!focusRequested) {
                            focusRequested = true
                            runCatching { focusRequester.requestFocus() }
                        }
                    }
                    .onFocusChanged { focused = it.isFocused }
                    .testTag("setting-edit-$title"),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (tryCommit()) onDismiss() }) {
                Text(stringResource(R.string.settings_numeric_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.design_cancel)) } },
    )
}

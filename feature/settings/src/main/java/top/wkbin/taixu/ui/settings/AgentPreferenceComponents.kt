package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSectionTitle

@Composable
internal fun BaseCommandTimeoutSliderRow(
    currentValue: Int,
    onValueChange: (Int) -> Unit,
) {
    var sliderMinutes by remember(currentValue) {
        mutableFloatStateOf((currentValue / 60f).coerceIn(1f, 60f))
    }
    top.wkbin.taixu.ui.components.RuntimeSliderPreference(
        value = sliderMinutes,
        onValueChange = { sliderMinutes = it },
        modifier = Modifier.fillMaxWidth(),
        title = "Default base command timeout",
        summary = "Applies to normal foreground commands; the Model can set 1–60 minutes for a single command, and long-running Tasks should use the process Tool",
        valueText = "${sliderMinutes.toInt()} min",
        valueRange = 1f..60f,
        steps = 58,
        onValueChangeFinished = { onValueChange(sliderMinutes.toInt() * 60) },
    )
}

@Composable
internal fun RoundsSliderRow(
    currentValue: Int,
    onValueChange: (Int) -> Unit,
) {
    var sliderVal by remember(currentValue) { mutableFloatStateOf(currentValue.toFloat()) }
    top.wkbin.taixu.ui.components.RuntimeSliderPreference(
        value = sliderVal,
        onValueChange = { sliderVal = it },
        modifier = Modifier.fillMaxWidth(),
        title = "Max Tool rounds per turn",
        summary = "Prevents the Model from getting stuck in endless loops on complex Tasks; when the limit is reached, the auto-continue checkpoint below takes over",
        valueText = "${sliderVal.toInt()} rounds",
        valueRange = 10f..300f,
        steps = 28,
        onValueChangeFinished = { onValueChange(sliderVal.toInt()) },
    )
}

@Composable
internal fun AgentBlockTitle(title: String) {
    RuntimeSectionTitle(resolveLegacyString(title))
}

@Composable
internal fun AgentToggleRow(
    icon: RuntimeIconName, title: String, subtitle: String,
    checked: Boolean, onCheckedChange: (Boolean) -> Unit,
) = ToggleRow(icon, title, subtitle, checked, onCheckedChange)

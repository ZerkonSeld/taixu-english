package top.wkbin.taixu.ui.settings

import androidx.annotation.StringRes
import top.wkbin.taixu.feature.settings.R

/** Hashline 设置文案的旧字符串桥。先于总表匹配，避免把整段 when 留在 [SettingsLocalization]。 */
@StringRes
internal fun hashlineLegacyString(source: String): Int? = when (source) {
    "Hashline editing" -> R.string.settings_text_0351
    "read attaches line anchors by default" -> R.string.settings_text_0352
    "When off, read no longer outputs the n:h| prefix by default; the tool parameter can still pass anchors=true explicitly" -> R.string.settings_text_0353
    "Allow Hashline ops editing" -> R.string.settings_text_0354
    "When off, edit rejects ops and only oldText/newText can be used" -> R.string.settings_text_0355
    "Allow legacy oldText editing" -> R.string.settings_text_0356
    "When off, only anchor ops can be used; kept on by default during the observation period" -> R.string.settings_text_0357
    "Off by default; oldText/newText is only accepted when enabled (for weaker models)" -> R.string.settings_text_0363
    "Cumulative edit counts (kept across launches)" -> R.string.settings_text_0358
    "Refresh" -> R.string.settings_text_0359
    "Reset" -> R.string.settings_text_0360
    "Observation tip: ops are fairly stable and legacy still fails; consider turning off \"Allow legacy oldText editing\"" -> R.string.settings_text_0361
    "Turn off legacy editing" -> R.string.settings_text_0362
    "Observation tip: the model still submits many rejected oldText edits and ops are not clearly working yet; consider temporarily enabling \"Allow legacy oldText editing\"" -> R.string.settings_text_0364
    "Temporarily enable legacy editing" -> R.string.settings_text_0365
    else -> null
}

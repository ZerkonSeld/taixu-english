package top.wkbin.taixu.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import top.wkbin.taixu.ui.miuix.Surface
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.ui.theme.TaiXuTheme

@Preview(name = "Expressive · compact", widthDp = 320, locale = "zh")
@Preview(name = "Expressive · large font", widthDp = 320, fontScale = 1.3f, locale = "zh")
@Preview(name = "Expressive · dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RuntimeButtonsPreview() {
    TaiXuTheme(dynamicColor = false) {
        Surface {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RuntimeActionRow {
                    RuntimeButton(onClick = {}) { Text("Start") }
                    RuntimeFilledTonalButton(onClick = {}) { Text("Edit config") }
                    RuntimeOutlinedButton(onClick = {}) { Text("Import") }
                    RuntimeTextButton(onClick = {}) { Text("Cancel") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeButton(onClick = {}, enabled = false) { Text("Unavailable") }
                    RuntimeIconButton(onClick = {}, contentDescription = "Add") {
                        RuntimeIcon(name = RuntimeIconName.Plus)
                    }
                }
            }
        }
    }
}

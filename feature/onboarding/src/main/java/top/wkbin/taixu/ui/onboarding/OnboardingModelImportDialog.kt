package top.wkbin.taixu.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeTextButton

/**
 * 引导页专属 JSON 模型导入弹窗
 */
@Composable
internal fun OnboardingModelImportDialog(
    onDismiss: () -> Unit,
    onImportJson: (String) -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var jsonText by remember { mutableStateOf("") }
    val context = LocalContext.current

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader().readText()
                }
            }.onSuccess { fileContent ->
                if (!fileContent.isNullOrBlank()) {
                    jsonText = fileContent
                    selectedTab = 0
                    Toast.makeText(context, "File content loaded", Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                Toast.makeText(context, "Failed to read file: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RuntimeIcon(RuntimeIconName.Download, Modifier.size(20.dp), RuntimeTheme.colorScheme.onSurface)
                Text("Import Model configuration", fontWeight = FontWeight.Medium)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                top.wkbin.taixu.ui.components.RuntimeSegmentedControl(
                options = listOf(
                    "Paste from clipboard",
                    "Choose local file",
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
            )

                if (selectedTab == 0) {
                    RuntimeFilledTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        placeholder = { Text("Paste exported JSON Model configuration (single or bundle supported)") },
                        textStyle = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        shape = RuntimeTheme.shapes.medium,
                    )

                    RuntimeOutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = clipboard?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            if (clipText.isNotBlank()) {
                                jsonText = clipText
                            } else {
                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                            ) {
                        Text("Paste clipboard content in one tap")
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RuntimeOutlinedButton(
                            onClick = {
                                filePickerLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                RuntimeIcon(RuntimeIconName.File, Modifier.size(16.dp))
                                Text("Choose local JSON file")
                            }
                        }
                        if (jsonText.isNotBlank()) {
                            Text(
                                text = "Loaded ${jsonText.length} characters",
                                style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            RuntimeTextButton(
                onClick = { onImportJson(jsonText) },
                enabled = jsonText.isNotBlank(),
            ) {
                Text("Load configuration")
            }
        },
        dismissButton = {
            RuntimeTextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

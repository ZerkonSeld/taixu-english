package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.tools.AgentProviderDefinition
import top.wkbin.taixu.core.tools.ProviderGroup
import top.wkbin.taixu.ui.components.*

@Composable
internal fun ProviderPickerDialog(
    providers: List<AgentProviderDefinition>,
    currentProviderId: String,
    onDismiss: () -> Unit,
    onSelect: (AgentProviderDefinition) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf<ProviderGroup?>(null) }
    val filtered = remember(providers, query, group) {
        providers.filter { item ->
            (group == null || item.group == group) && (query.isBlank() ||
                listOf(item.name, item.id, item.baseUrl).any { it.contains(query.trim(), true) })
        }
    }
    RuntimeSelectionSheet(title = "Choose a Provider preset", subtitle = "After choosing a preset you can still edit the endpoint URL and models", onDismissRequest = onDismiss) {
        RuntimeSearchBar(query, { query = it }, Modifier.fillMaxWidth(), placeholder = "Search Provider name or endpoint")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                RuntimeFilterChip(group == null, { group = null }, label = { Text("All") }, shape = RuntimeTheme.shapes.small)
            }
            items(ProviderGroup.entries) { option ->
                RuntimeFilterChip(group == option, { group = option }, label = { Text(providerGroupLabel(option)) },
                    shape = RuntimeTheme.shapes.small)
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).runtimeListScrollEffects(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (filtered.isEmpty()) item {
                Text("No matching Provider found", Modifier.padding(vertical = 24.dp), style = RuntimeTheme.typography.bodyMedium,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant)
            }
            items(filtered, key = { it.id }) { option ->
                RuntimeSelectionRow(headline = option.name, selected = option.id == currentProviderId,
                    onClick = { onSelect(option) },
                    supportingText = providerGroupLabel(option.group) + " · " + option.baseUrl.ifBlank { "Custom endpoint URL" },
                    leadingContent = { ProviderBadge(providerIdOrName = option.id, size = 32.dp) })
            }
        }
    }
}

private fun providerGroupLabel(group: ProviderGroup): String = when (group) {
    ProviderGroup.OFFICIAL -> "Official"
    ProviderGroup.CHINA -> "China"
    ProviderGroup.AGGREGATOR -> "Aggregator"
    ProviderGroup.LOCAL -> "Local"
    ProviderGroup.CUSTOM -> "Custom"
}

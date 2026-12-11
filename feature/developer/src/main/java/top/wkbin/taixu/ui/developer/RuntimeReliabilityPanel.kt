package top.wkbin.taixu.ui.developer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.runtime.SafeModeState
import top.wkbin.taixu.ui.components.IconTile
import top.wkbin.taixu.ui.components.InfoRow
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.SectionHeader
import top.wkbin.taixu.ui.components.StatusBadge
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.developer.LocalizedText as Text
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.squircle.squircleBackground

@Composable
internal fun RuntimeReliabilityPanel(
    viewModel: RuntimeReliabilityViewModel? = previewOrNull { koinViewModel() },
) {
    val state by viewModel?.uiState?.collectAsStateWithLifecycle()
        ?: previewStateOf(RuntimeReliabilityUiState())

    SectionHeader("Runtime self-healing & snapshots", "PRoot process reaping, .l2s migration, LKG health baseline and container snapshot backup")

    state.statusMessage?.let { msg ->
        NoticeBanner(text = msg, isError = state.statusIsError)
    }

    RuntimeCard(Modifier.fillMaxWidth()) {
        val report = state.report
        val safeState = report?.safeMode?.state ?: SafeModeState.OFF
        val safeBadge = when (safeState) {
            SafeModeState.OFF -> "Running normally"
            SafeModeState.PROBATION -> "Recovery observation period"
            SafeModeState.ON -> "Rescue mode"
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconTile(RuntimeIconName.Shield)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Self-healing diagnostics (${state.selectedDistro})", style = RuntimeTheme.typography.titleMedium)
                Text(
                    if (report == null) "Collecting diagnostic baseline…"
                    else "Errors ${report.recentErrorCount} · Stage events ${report.recentStageCount}",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusBadge(safeBadge)
        }
        if (state.installedDistros.size > 1) {
            Spacer(Modifier.height(10.dp))
            RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                state.installedDistros.forEach { distro ->
                    RuntimeOutlinedButton(
                        onClick = { viewModel?.selectDistro(distro) },
                        enabled = !state.busy && distro != state.selectedDistro,
                    ) { Text(distro) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        InfoRow("High-risk startup config", "${report?.hazards?.size ?: 0} items")
        Spacer(Modifier.height(6.dp))
        val l2sText = report?.l2sSummary?.let {
            if (!it.present) "None" else "${it.entryCount} entries (${if (it.isSymlinkHazard) "bad links" else "OK"})"
        } ?: "-"
        InfoRow("PRoot .l2s cache", l2sText)
        Spacer(Modifier.height(6.dp))
        val lkgText = state.lkgSnapshot?.let { snap ->
            "${formatTimestamp(snap.recordedAtMs)} · Tools ${snap.installedTools.size}"
        } ?: "Not pinned yet"
        InfoRow("LKG health baseline", lkgText)

        report?.recommendations?.take(3)?.takeIf { it.isNotEmpty() }?.let { tips ->
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleBackground(RuntimeTheme.colorScheme.surfaceContainer, 12.dp)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tips.forEach { tip ->
                    Text("• $tip", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
            RuntimeOutlinedButton(onClick = { viewModel?.refresh() }, enabled = !state.busy) { Text("Refresh") }
            RuntimeOutlinedButton(onClick = { viewModel?.reapOrphanedProot() }, enabled = !state.busy) { Text("Clean orphan processes") }
            RuntimeOutlinedButton(onClick = { viewModel?.materializeL2s() }, enabled = !state.busy) { Text("Materialize .l2s") }
        }
        Spacer(Modifier.height(8.dp))
        RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
            RuntimeOutlinedButton(onClick = { viewModel?.pinLkgNow() }, enabled = !state.busy) { Text("Pin LKG") }
            if ((report?.hazards?.size ?: 0) > 0) {
                RuntimeButton(onClick = { viewModel?.quarantineAllHazards() }, enabled = !state.busy) { Text("Quarantine high-risk items") }
            }
            if (safeState == SafeModeState.ON) {
                RuntimeButton(onClick = { viewModel?.toggleSafeMode(enter = false) }, enabled = !state.busy) { Text("Exit rescue") }
            } else {
                RuntimeTextButton(onClick = { viewModel?.toggleSafeMode(enter = true) }, enabled = !state.busy) { Text("Enter rescue") }
            }
        }
    }

    RuntimeSnapshotCard(state = state, viewModel = viewModel)
}

private fun formatTimestamp(ms: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))

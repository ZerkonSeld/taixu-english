package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import top.wkbin.taixu.runtime.StorageAgeStat
import top.wkbin.taixu.runtime.StorageCategory
import top.wkbin.taixu.runtime.StorageEntry
import top.wkbin.taixu.runtime.StorageLargeFile
import top.wkbin.taixu.runtime.StorageRiskLevel
import top.wkbin.taixu.runtime.StorageSizeBucket
import top.wkbin.taixu.runtime.StorageTypeStat
import top.wkbin.taixu.runtime.StorageUsage
import top.wkbin.taixu.ui.components.FoldablePreviews
import top.wkbin.taixu.ui.components.RuntimePreview

private const val MB = 1024L * 1024

private fun sampleEntry(category: String, name: String, mb: Long, group: String = "debian", reclaim: Long = 0,
                        risk: StorageRiskLevel = StorageRiskLevel.READONLY) = StorageEntry(
    id = "$category:$name", name = name, detail = "Sample data", bytes = mb * MB, cleanable = reclaim > 0, riskLevel = risk,
    reclaimableBytes = reclaim * MB, group = group, fileCount = (mb * 37).toInt(),
    newestModified = System.currentTimeMillis() - mb * 3_600_000,
)

private fun sampleCategory(id: String, name: String, vararg entries: StorageEntry) = StorageCategory(
    id = id, name = name, description = "Sample category description", bytes = entries.sumOf { it.bytes }, entries = entries.toList(),
    reclaimableBytes = entries.sumOf { it.reclaimableBytes }, cleanable = entries.any { it.cleanable },
    fileCount = entries.sumOf { it.fileCount },
)

internal fun sampleStorageUsage(): StorageUsage {
    val categories = listOf(
        sampleCategory("system", "Linux system", sampleEntry("system", "System programs /usr", 1800), sampleEntry("system", "Package database /var/lib", 260)),
        sampleCategory("toolchains", "Dev environments & runtimes", sampleEntry("toolchains", "android-sdk", 2400), sampleEntry("toolchains", "flutter", 1300),
            sampleEntry("toolchains", "~/.rustup", 900)),
        sampleCategory("projects", "Projects & Workspace", sampleEntry("projects", "Sources & artifacts", 420, "demo-app"),
            sampleEntry("projects", "Gradle cache", 310, "demo-app", 180, StorageRiskLevel.CAUTION)),
        sampleCategory("plugins", "Plugins & models", sampleEntry("plugins", "llama · data & models", 3900)),
        sampleCategory("cache", "Caches & install resources", sampleEntry("cache", "Gradle downloaded dependencies", 1100, reclaim = 640, risk = StorageRiskLevel.CAUTION),
            sampleEntry("cache", "APT downloaded packages", 230, reclaim = 230, risk = StorageRiskLevel.CAUTION)),
        sampleCategory("logs", "Logs & temp files", sampleEntry("logs", "Runtime logs", 64, "Apps", 48, StorageRiskLevel.SAFE)),
        sampleCategory("app_data", "App data", sampleEntry("app_data", "WebView data", 120, "Apps")),
    )
    return StorageUsage(
        availableBytes = 38_000 * MB, deviceTotalBytes = 128_000 * MB, categories = categories,
        safeCleanableBytes = 48 * MB, cautionCleanableBytes = 1050 * MB, projectCleanableBytes = 180 * MB,
        totalFiles = 412_345, totalDirectories = 51_200, scanDurationMs = 4_200,
        fileTypes = listOf(StorageTypeStat("model", "Models & databases", 3900 * MB, 12), StorageTypeStat("binary", "Programs & libraries", 3100 * MB, 9000),
            StorageTypeStat("archive", "Archives & installers", 1500 * MB, 800), StorageTypeStat("code", "Sources & scripts", 900 * MB, 120_000)),
        ageBuckets = listOf(StorageAgeStat("week", "Within 7 days", 900 * MB, 3000), StorageAgeStat("month", "Within 30 days", 2100 * MB, 9000),
            StorageAgeStat("quarter", "Within 90 days", 4200 * MB, 80_000), StorageAgeStat("year", "Within 1 year", 3600 * MB, 200_000),
            StorageAgeStat("older", "Over 1 year", 2000 * MB, 120_000)),
        sizeBuckets = listOf(StorageSizeBucket("tiny", "< 64 KB", 1200 * MB, 380_000), StorageSizeBucket("small", "64 KB – 1 MB", 2100 * MB, 25_000),
            StorageSizeBucket("medium", "1 – 16 MB", 3300 * MB, 1200), StorageSizeBucket("large", "16 – 128 MB", 2600 * MB, 80),
            StorageSizeBucket("huge", "≥ 128 MB", 3900 * MB, 3)),
        largestFiles = listOf(
            StorageLargeFile("debian:/opt/taixu/data/llama/qwen.gguf", 3800 * MB, System.currentTimeMillis(), "plugins", "llama · data & models"),
            StorageLargeFile("debian:~/.gradle/caches/modules-2/files-2.1/aapt2.jar", 210 * MB, 0, "cache", "Gradle downloaded dependencies"),
        ),
    )
}

@FoldablePreviews
@Preview(name = "Advanced Settings · Narrow screen large font", widthDp = 320, heightDp = 720, fontScale = 1.3f, locale = "zh")
@Preview(name = "Detail · Dark", widthDp = 360, heightDp = 800, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, locale = "en")
@Composable
private fun StorageUsageScreenPreview() {
    RuntimePreview {
        StorageUsageScreen(onBack = { }, viewModel = null, previewState = StorageUsageUiState(usage = sampleStorageUsage()))
    }
}

@Preview(name = "Storage · Treemap", widthDp = 360, heightDp = 800, locale = "zh")
@Composable
private fun StorageTreemapPreview() {
    RuntimePreview {
        StorageUsageScreen(onBack = { }, viewModel = null,
            previewState = StorageUsageUiState(usage = sampleStorageUsage(), viewMode = StorageViewMode.TREEMAP))
    }
}

@Preview(name = "Storage · Ring chart", widthDp = 360, heightDp = 800, locale = "zh")
@Composable
private fun StorageSunburstPreview() {
    RuntimePreview {
        StorageUsageScreen(onBack = { }, viewModel = null,
            previewState = StorageUsageUiState(usage = sampleStorageUsage(), viewMode = StorageViewMode.SUNBURST))
    }
}

@Preview(name = "Storage · Analysis", widthDp = 360, heightDp = 800, locale = "zh")
@Composable
private fun StorageInsightsPreview() {
    RuntimePreview {
        StorageUsageScreen(onBack = { }, viewModel = null,
            previewState = StorageUsageUiState(usage = sampleStorageUsage(), viewMode = StorageViewMode.INSIGHTS))
    }
}

package top.wkbin.taixu.plugin.cli

internal fun compareIntegrity(expected: Map<String, String>, actual: Map<String, String>): List<String> {
    val issues = mutableListOf<String>()
    (expected.keys - actual.keys).sorted().forEach { issues += "Missing payload file: $it" }
    (actual.keys - expected.keys).sorted().forEach { issues += "payload file not declared in manifest: $it" }
    (expected.keys intersect actual.keys).sorted().forEach { path ->
        if (expected.getValue(path) != actual.getValue(path)) issues += "SHA-256 mismatch: $path"
    }
    return issues
}

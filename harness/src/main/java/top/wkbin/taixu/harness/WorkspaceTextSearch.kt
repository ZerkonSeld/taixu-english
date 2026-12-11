package top.wkbin.taixu.harness

import java.io.File
import java.io.IOException
import java.nio.channels.Channels
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import top.wkbin.taixu.harness.text.SearchSnippetWindow
import top.wkbin.taixu.runtime.environment.HashlineAnchors

/** App-uid literal search; the caller first resolves the requested path with its normal workspace policy. */
internal class WorkspaceTextSearch(
    private val walk: (Path, SimpleFileVisitor<Path>) -> Unit = { root, visitor -> Files.walkFileTree(root, emptySet(), 16, visitor); Unit },
    private val clock: () -> Long = System::nanoTime,
) {
    suspend fun search(root: File, query: String, maxResults: Int, redactLine: (String) -> String = { it }): String {
        require(query.isNotBlank() && query.length <= 256 && query.none { it == '\n' || it == '\r' || it == '\u0000' }) {
            "query must be non-empty single-line literal text of 1–256 characters"
        }
        require(maxResults in 1..100) { "max_results must be 1–100" }
        val context = currentCoroutineContext()
        context.ensureActive()
        val start = clock()
        val base = root.toPath().toRealPath()
        val labelBase = if (root.isDirectory) base else base.parent
        val matches = mutableListOf<String>()
        var entries = 0
        var bytes = 0L
        var skipped = 0
        var stopped = false
        fun active(): Boolean {
            context.ensureActive()
            val allowed = entries <= MAX_ENTRIES && bytes < MAX_TOTAL_BYTES &&
                matches.size < maxResults && clock() - start < MAX_NANOS
            if (!allowed) stopped = true
            return allowed
        }
        val visitor = object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                entries++
                if (!active()) return FileVisitResult.TERMINATE
                if (dir != base && dir.fileName.toString() in EXCLUDED) return FileVisitResult.SKIP_SUBTREE
                // NOFOLLOW traversal plus real-path confinement; concurrent mutation is not an atomic snapshot.
                if (!dir.toRealPath().startsWith(base)) {
                    skipped++; return FileVisitResult.SKIP_SUBTREE
                }
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                entries++
                if (!active()) return FileVisitResult.TERMINATE
                if (!attrs.isRegularFile || attrs.size() > MAX_FILE_BYTES) {
                    skipped++; return FileVisitResult.CONTINUE
                }
                try {
                    if (!file.toRealPath(LinkOption.NOFOLLOW_LINKS).startsWith(base)) {
                        skipped++; return FileVisitResult.CONTINUE
                    }
                    val content = Channels.newInputStream(Files.newByteChannel(file,
                        setOf<OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))).use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (active()) {
                            val size = input.read(buffer, 0, minOf(buffer.size.toLong(), MAX_TOTAL_BYTES - bytes).toInt())
                            if (size < 0) break
                            bytes += size
                            output.write(buffer, 0, size)
                            if (output.size() > MAX_FILE_BYTES) { skipped++; return FileVisitResult.CONTINUE }
                        }
                        if (stopped) return FileVisitResult.TERMINATE
                        output.toByteArray()
                    }
                    if (content.any { it == 0.toByte() }) { skipped++; return FileVisitResult.CONTINUE }
                    val relative = labelBase.relativize(file).toString().replace('\\', '/')
                    HashlineAnchors.logicalLines(content.toString(Charsets.UTF_8)).forEachIndexed { index, rawLine ->
                        if (!active()) return FileVisitResult.TERMINATE
                        val line = HashlineAnchors.normalizeLine(rawLine)
                        if (line.contains(query)) {
                            val redacted = redactLine(line)
                            val position = redacted.indexOf(query).takeIf { it >= 0 } ?: line.indexOf(query).coerceAtMost(redacted.length)
                            val excerpt = SearchSnippetWindow.excerptAround(redacted, position, contextBefore = 80, maxChars = 400)
                            // 哈希按磁盘原行计算（非 excerpt），便于 edit ops 直接引用。
                            val anchor = HashlineAnchors.anchorOf(index + 1, rawLine)
                            matches += "$relative:$anchor|$excerpt"
                            if (!active()) return FileVisitResult.TERMINATE
                        }
                    }
                } catch (_: IOException) { skipped++ }
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                entries++; skipped++
                return if (active()) FileVisitResult.CONTINUE else FileVisitResult.TERMINATE
            }
        }
        walk(base, visitor)
        return buildString {
            append("[Literal search: paths relative to the requested directory (parent directory for a single file); matches ${matches.size}; read $bytes bytes; skipped $skipped items; ")
            append(if (stopped || skipped > 0) "Results incomplete" else "Scan of range completed")
            append("; max depth 16; excluded ${EXCLUDED.joinToString(",")}; each line shows at most 400 characters around the match]\n")
            append(matches.joinToString("\n").ifBlank { "No matches found (subject to the above scope and limits)" })
        }
    }

    private companion object {
        const val MAX_ENTRIES = 5000
        const val MAX_FILE_BYTES = 1024 * 1024
        const val MAX_TOTAL_BYTES = 8 * 1024 * 1024L
        const val MAX_NANOS = 5_000_000_000L
        val EXCLUDED = setOf(".git", ".gradle", "node_modules", "build", ".taixu-outputs")
    }
}

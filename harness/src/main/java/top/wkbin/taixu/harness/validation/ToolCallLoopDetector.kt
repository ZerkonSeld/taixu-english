package top.wkbin.taixu.harness.validation

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import top.wkbin.taixu.harness.effects.safePrefixEnd

/**
 * 智能体工具调用死循环与重复调用检测器。
 *
 * 专门防御以下异常行为：
 * 1. 同一工具使用完全相同的参数连续失败多次（盲目重试而不纠错）；
 * 2. 相同工具调用序列在多轮对话中反复空转（无论成功与否，没有取得实质性进展）；
 * 3. 参数校验连续失败却不按 Schema 修正；
 * 4. 同一 path 上连续 Hashline STALE（改 ops 盲试）却不先 read。
 */
class ToolCallLoopDetector(
    private val maxSameCallFailures: Int = 2,
    private val maxIdenticalCallsStreak: Int = 3,
    private val maxHashlineStalePerPath: Int = 2,
) {
    private val callHistory = mutableListOf<CallRecord>()

    data class CallRecord(
        val toolName: String,
        val argsJson: String,
        var success: Boolean? = null,
        /** 相同 (tool, args) 的上一次调用输出是否发生了变化：变了 = 有进展，不计入空转。 */
        var outputChanged: Boolean = false,
        val timestamp: Long = System.currentTimeMillis(),
    )

    /** (toolName:argsJson) → 上一次输出的指纹，用于识别"参数相同但结果在变"的合法轮询。 */
    private val lastOutputFingerprints = mutableMapOf<String, Int>()

    /** path → 连续 HASHLINE_STALE 次数；成功 read 同 path 清零。 */
    private val hashlineStaleByPath = mutableMapOf<String, Int>()

    /** 最近编造的工具名；名称每次都换时，按"同名同参失败"的规则抓不到。 */
    private val unknownToolAttempts = mutableListOf<String>()

    sealed interface LoopVerdict {
        data object Pass : LoopVerdict
        data class Warn(val message: String) : LoopVerdict
        data class Block(val reason: String, val guidance: String) : LoopVerdict
    }

    /**
     * 在工具执行前进行循环检测。
     *
     * @param toolName 工具 API 名称
     * @param args 工具入参
     * @return 检测裁决结果
     */
    @Synchronized
    fun evaluate(toolName: String, args: JsonObject): LoopVerdict {
        val currentArgsJson = canonical(args).toString()
        // 窗口须显著大于单轮工具上限（默认 12）：跨轮震荡的模式可能被同轮后续调用推出
        // 小窗口而逃过检测；上限 50 条历史内取 30 是覆盖与噪声的平衡。
        val recentCalls = callHistory.takeLast(30)

        // 0. 同 path 连续 Hashline STALE：即使用不同 ops 盲试也拦截，强制先 read。
        if (isEditTool(toolName)) {
            val path = pathOf(args)
            val staleStreak = path?.let(::staleStreakOf) ?: 0
            if (path != null && staleStreak >= maxHashlineStalePerPath) {
                // 提示沿用模型本次传入的路径写法，避免把相对路径篡改成不可读的 `/src/...`。
                val shown = rawPathOf(args) ?: path
                return LoopVerdict.Block(
                    reason = "Hashline infinite loop detected: `$shown` has hit HASHLINE_STALE $staleStreak times in a row",
                    guidance = buildString {
                        append("[Forcibly blocked blind retries with stale anchors]\n")
                        append("The Hashline anchors for file `$shown` have been stale $staleStreak times in a row; further changing ops won't help.\n\n")
                        append("Please immediately:\n")
                        append("1. Call `read(\"$shown\")` (with suitable offset/limit if needed) to get the latest `n:h` anchors;\n")
                        append("2. Rebuild ops using only the anchors returned by this read;\n")
                        append("3. Do not blindly retry the same spot with a guessed oldText/newText.")
                    },
                )
            }
        }

        // 1. 检测连续相同调用的失败历史
        val sameFailedStreak = recentCalls.reversed().takeWhile { record ->
            record.toolName.equals(toolName, ignoreCase = true) &&
                record.argsJson == currentArgsJson &&
                record.success == false
        }.count()

        if (sameFailedStreak >= maxSameCallFailures) {
            return LoopVerdict.Block(
                reason = "Infinite loop detected: tool `$toolName` failed $sameFailedStreak times in a row with exactly the same arguments",
                guidance = buildString {
                    append("[This repeated call was forcibly blocked; reflection required]\n")
                    append("You keep issuing exactly the same failing operation: `$toolName(${previewArguments(currentArgsJson)})`.\n")
                    append("This is typical infinite-loop behavior; execution has been blocked.\n\n")
                    append("Immediately perform the following reflection and strategy change:\n")
                    append("1. **Find the root cause**: read the previous error output carefully and analyze the specific cause of the last few failures (wrong path? content mismatch? missing argument? missing dependency?);\n")
                    append("2. **No retries**: never issue exactly the same call again;\n")
                    append("3. **Change strategy**:\n")
                    append("   - If `edit` failed: first `read` to get the latest `n:h` anchors and prefer retrying with ops; legacy oldText must match verbatim and uniquely, no blind guessing;\n")
                    append("   - If a `base` command failed: call `read`/`base` to check the environment, paths or logs, or switch to another approach;\n")
                    append("   - If a tool or capability is missing: clearly explain to the user the obstacle encountered and the steps already completed.")
                },
            )
        }

        // 2. 检测完全相同的调用连续出现（即使成功也可能是无进展空转）。
        // 输出有变化的不计入：`process logs`/`read` 轮询增长中的日志时参数完全相同，
        // 但每次输出都在变，这正是被提示词鼓励的合法用法，按字面判空转会误杀。
        val identicalStreak = recentCalls.reversed().takeWhile { record ->
            record.toolName.equals(toolName, ignoreCase = true) &&
                record.argsJson == currentArgsJson &&
                !record.outputChanged
        }.count()

        if (identicalStreak >= maxIdenticalCallsStreak) {
            return LoopVerdict.Block(
                reason = "Repeated idle loop detected: tool `$toolName` ran $identicalStreak times in a row with no change in arguments or output",
                guidance = buildString {
                    append("[This no-progress repeated call was forcibly blocked]\n")
                    append("You have run exactly the same operation `$toolName` $identicalStreak times in a row; the system detected that the task is stalled in an idle loop.\n")
                    append("Break out of the current loop, summarize the information gathered, move on to the next stage or report to the user.")
                },
            )
        }

        // 3. 检测多工具交替震荡死循环（例如 A -> B -> A -> B 或 A -> B -> C -> A -> B -> C）
        val simulatedHistory = recentCalls.map { "${it.toolName.lowercase()}:${it.argsJson}" } + "${toolName.lowercase()}:$currentArgsJson"
        for (period in 2..3) {
            if (simulatedHistory.size >= period * 3) {
                val cycle1 = simulatedHistory.takeLast(period)
                val cycle2 = simulatedHistory.dropLast(period).takeLast(period)
                val cycle3 = simulatedHistory.dropLast(period * 2).takeLast(period)
                if (cycle1 == cycle2 && cycle2 == cycle3) {
                    return LoopVerdict.Block(
                        reason = "Oscillating infinite loop detected: the tool call sequence alternated with period $period 3 times",
                        guidance = buildString {
                            append("[Oscillating infinite loop forcibly blocked]\n")
                            append("You keep alternating the same sequence of operations (period $period).\n")
                            append("The system detected that the task is stuck oscillating back and forth; execution has been blocked.\n\n")
                            append("Immediately reflect on the following:\n")
                            append("1. Why could the result of the previous step not advance the task?\n")
                            append("2. Stop the current loop pattern immediately and switch to a new approach, or report the current obstacle to the user.")
                        },
                    )
                }
            }
        }

        return LoopVerdict.Pass
    }

    /**
     * 未知工具名的累计升级。
     *
     * 模型编造工具名时往往每次换一个（bash → shell → sh），同名同参的失败规则抓不到，
     * 整轮预算会被耗在猜名字上。连续第 [MAX_UNKNOWN_TOOL_ATTEMPTS] 次起返回升级提示，
     * 由调用方拼在常规的"未知工具"清单之后。
     */
    @Synchronized
    fun unknownToolEscalation(toolName: String): String? {
        unknownToolAttempts.add(toolName)
        while (unknownToolAttempts.size > MAX_UNKNOWN_TOOL_ATTEMPTS) unknownToolAttempts.removeAt(0)
        if (unknownToolAttempts.size < MAX_UNKNOWN_TOOL_ATTEMPTS) return null
        return "[Called non-existent tools $MAX_UNKNOWN_TOOL_ATTEMPTS times in a row] Recent attempts: " +
            unknownToolAttempts.joinToString(", ") +
            ". Stop guessing tool names: copy a name verbatim from the list above and try again; if the needed capability is truly missing, tell the user directly."
    }

    /**
     * 登记单次工具调用的开始。
     */
    @Synchronized
    fun recordIntent(toolName: String, args: JsonObject) {
        callHistory.add(CallRecord(toolName = toolName, argsJson = canonical(args).toString()))
        // 限制历史记录上限
        if (callHistory.size > 50) {
            callHistory.removeAt(0)
        }
    }

    /**
     * 记录单次工具调用的结算结果。
     *
     * @param output 工具输出正文（可空）。相同 (tool, args) 之间输出发生变化时标记
     *  [CallRecord.outputChanged]，使结果感知的空转检测不再误杀合法轮询。
     * @param metadata 工具结果元数据；含 `hashline_error=HASHLINE_STALE` 时计入同 path 过期计数。
     */
    @Synchronized
    fun recordSettled(
        toolName: String,
        args: JsonObject,
        success: Boolean,
        output: String? = null,
        metadata: Map<String, String> = emptyMap(),
    ) {
        // 任何一个真实工具的调用成功，都说明模型已从"猜名字"里恢复，累计清零。
        if (success) unknownToolAttempts.clear()
        val currentArgsJson = canonical(args).toString()
        val lastRecord = callHistory.lastOrNull {
            it.toolName.equals(toolName, ignoreCase = true) && it.argsJson == currentArgsJson && it.success == null
        }
        if (lastRecord != null) {
            lastRecord.success = success
            lastRecord.outputChanged = markOutputProgress(toolName, currentArgsJson, output)
        } else {
            callHistory.add(
                CallRecord(
                    toolName = toolName,
                    argsJson = currentArgsJson,
                    success = success,
                    outputChanged = markOutputProgress(toolName, currentArgsJson, output),
                ),
            )
            if (callHistory.size > 50) callHistory.removeAt(0)
        }
        trackHashlineStale(toolName, args, success, metadata)
    }

    /** 相同 (tool, args) 的输出与上一次相比是否发生变化；同时滚动更新指纹。 */
    private fun markOutputProgress(toolName: String, argsJson: String, output: String?): Boolean {
        if (output == null) return false
        val key = "${toolName.lowercase()}:$argsJson"
        val fingerprint = output.hashCode()
        val previous = lastOutputFingerprints.put(key, fingerprint)
        return previous != null && previous != fingerprint
    }

    private fun trackHashlineStale(
        toolName: String,
        args: JsonObject,
        success: Boolean,
        metadata: Map<String, String>,
    ) {
        val path = pathOf(args) ?: return
        if (isReadTool(toolName) && success) {
            // 模型可能用相对路径 edit、却用 /workspace 前缀或带 :1-80 行窗 read；
            // 统一按后缀命中清空，否则过期计数永远无法归零。
            hashlineStaleByPath.keys.filter { samePath(it, path) }.forEach(hashlineStaleByPath::remove)
            return
        }
        if (!isEditTool(toolName)) return
        if (success) {
            hashlineStaleByPath.keys.filter { samePath(it, path) }.forEach(hashlineStaleByPath::remove)
            return
        }
        val code = metadata["hashline_error"].orEmpty()
        if (code == "HASHLINE_STALE" || code == "stale") {
            hashlineStaleByPath[path] = staleStreakOf(path) + 1
        } else {
            // 非 STALE 的 edit 失败打断「连续过期盲试」计数，避免与其它错误混叠。
            hashlineStaleByPath.keys.filter { samePath(it, path) }.forEach(hashlineStaleByPath::remove)
        }
    }

    /** 同一文件的不同书写方式（相对 / /workspace 绝对 / 带行窗）视为同一 path。 */
    private fun samePath(left: String, right: String): Boolean =
        left == right || left.endsWith("/$right") || right.endsWith("/$left")

    private fun staleStreakOf(path: String): Int =
        hashlineStaleByPath.entries.filter { samePath(it.key, path) }.maxOfOrNull { it.value } ?: 0

    /**
     * 清空当前检测器的历史（在用户发送新消息或会话重置时调用）。
     */
    @Synchronized
    fun reset() {
        callHistory.clear()
        lastOutputFingerprints.clear()
        hashlineStaleByPath.clear()
        unknownToolAttempts.clear()
    }

    private fun canonical(value: JsonElement): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.toSortedMap().mapValues { canonical(it.value) })
        is JsonArray -> JsonArray(value.map(::canonical))
        else -> value
    }

    private fun rawPathOf(args: JsonObject): String? =
        (args["path"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun pathOf(args: JsonObject): String? {
        val raw = (args["path"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return raw.replace('\\', '/')
            // read 支持 `path:start-end` 行窗语法，尾缀不属于文件身份。
            .replace(Regex(""":\d+(?:-\d+)?$"""), "")
            .trimStart('/')
            .removePrefix("workspace/")
    }

    private fun isEditTool(name: String): Boolean = name.equals("edit", ignoreCase = true)

    private fun isReadTool(name: String): Boolean = name.equals("read", ignoreCase = true)

    companion object {
        private const val MAX_UNKNOWN_TOOL_ATTEMPTS = 3
        internal const val MAX_ARG_PREVIEW_CHARS = 240

        internal fun previewArguments(canonical: String, cap: Int = MAX_ARG_PREVIEW_CHARS): String {
            if (canonical.length <= cap) return canonical
            val end = safePrefixEnd(canonical, cap)
            return "${canonical.substring(0, end)}… (+${canonical.length - end} more chars)"
        }
    }
}

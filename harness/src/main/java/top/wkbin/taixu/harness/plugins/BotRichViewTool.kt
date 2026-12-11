package top.wkbin.taixu.harness.plugins

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal const val TAIXU_VIEW_FENCE_OPEN = "```taixu-view"
private val TAIXU_VIEW_FENCE_REGEX = Regex("""```taixu-view\s*\n?([\s\S]*?)```""")

internal fun extractTaixuViewFence(text: String?): String? {
    if (text.isNullOrBlank() || !text.contains(TAIXU_VIEW_FENCE_OPEN)) return null
    val matches = TAIXU_VIEW_FENCE_REGEX.findAll(text).map { it.value.trim() }.toList()
    if (matches.isEmpty()) return null
    return matches.joinToString("\n").take(4_500)
}

/**
 * 富视图内联卡片工具（`show-view`）：
 * 允许 Bot 在群聊与私聊中直接输出结构化指标看板（metrics）、对比表格（table）、键值清单（kv）及可点击的快捷回复选项（actions），
 * 由客户端 Compose 原生渲染为交互卡片，避免纯文本大段刷屏。
 */
internal fun botRichViewTools(): List<PluginTool> {
    val metricItemSchema = buildJsonObject {
        put("type", "object")
        put("required", buildJsonArray { add(JsonPrimitive("label")); add(JsonPrimitive("value")) })
        put("additionalProperties", false)
        put(
            "properties",
            buildJsonObject {
                put("label", pluginStringProperty("Metric name, e.g. \"Test pass rate\""))
                put("value", pluginStringProperty("Metric value, e.g. \"99.6%\" or \"142 ms\""))
                put("trend", pluginStringProperty("Optional trend or status marker, e.g. \"+4.2%\", \"Normal\", \"Alert\""))
            },
        )
    }
    val kvItemSchema = buildJsonObject {
        put("type", "object")
        put("required", buildJsonArray { add(JsonPrimitive("key")); add(JsonPrimitive("value")) })
        put("additionalProperties", false)
        put(
            "properties",
            buildJsonObject {
                put("key", pluginStringProperty("Field name"))
                put("value", pluginStringProperty("Field content"))
            },
        )
    }
    val schema = buildJsonObject {
        put("type", "object")
        put("required", buildJsonArray { add(JsonPrimitive("title")); add(JsonPrimitive("kind")) })
        put("additionalProperties", false)
        put(
            "properties",
            buildJsonObject {
                put(
                    "title",
                    buildJsonObject {
                        put("type", "string")
                        put("description", "Card main title")
                        put("minLength", 1)
                        put("maxLength", 120)
                    },
                )
                put(
                    "subtitle",
                    buildJsonObject {
                        put("type", "string")
                        put("description", "Optional subtitle or scope note")
                        put("maxLength", 240)
                    },
                )
                put(
                    "kind",
                    buildJsonObject {
                        put("type", "string")
                        put("description", "Card type: metrics (metrics dashboard), table (comparison table), kv (key-value spec card), actions (quick decision card)")
                        put(
                            "enum",
                            buildJsonArray {
                                listOf("metrics", "table", "kv", "actions").forEach { add(JsonPrimitive(it)) }
                            },
                        )
                    },
                )
                put(
                    "metrics",
                    buildJsonObject {
                        put("type", "array")
                        put("description", "List of metric items when kind=metrics (max 8 items)")
                        put("maxItems", 8)
                        put("items", metricItemSchema)
                    },
                )
                put(
                    "columns",
                    buildJsonObject {
                        put("type", "array")
                        put("description", "List of table header column names when kind=table (max 6 columns)")
                        put("maxItems", 6)
                        put("items", pluginStringProperty("Column name"))
                    },
                )
                put(
                    "rows",
                    buildJsonObject {
                        put("type", "array")
                        put("description", "2D row data when kind=table (max 20 rows)")
                        put("maxItems", 20)
                        put(
                            "items",
                            buildJsonObject {
                                put("type", "array")
                                put("description", "Array of cell texts for a single row")
                                put("maxItems", 6)
                                put("items", pluginStringProperty("Cell text"))
                            },
                        )
                    },
                )
                put(
                    "items",
                    buildJsonObject {
                        put("type", "array")
                        put("description", "List of key-value pairs when kind=kv (max 16 items)")
                        put("maxItems", 16)
                        put("items", kvItemSchema)
                    },
                )
                put(
                    "actions",
                    buildJsonObject {
                        put("type", "array")
                        put("description", "Optional list of quick reply button labels (tapping one sends it directly as a user message, max 6)")
                        put("maxItems", 6)
                        put(
                            "items",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "Button label, max 40 characters")
                                put("maxLength", 40)
                            },
                        )
                    },
                )
            },
        )
    }

    return listOf(
        PluginTool(
            id = "show-view",
            description = "Render a rich interactive view card inline in the current private or group chat bubble (supports metrics dashboard, table comparison, kv key-value spec card, actions quick-pick buttons). The card is shown automatically after the call; no need to paste the JSON again in the message body.",
            schema = schema,
        ) { request ->
            val args = request.arguments
            val title = args["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val kind = args["kind"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
            if (title.isEmpty()) return@PluginTool PluginToolOutput(false, "title cannot be empty")
            if (kind !in setOf("metrics", "table", "kv", "actions")) {
                return@PluginTool PluginToolOutput(false, "kind must be one of metrics / table / kv / actions")
            }
            val subtitle = args["subtitle"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val metrics = (args["metrics"] as? JsonArray).orEmpty().mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val label = obj["label"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val value = obj["value"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (label.isEmpty() || value.isEmpty()) return@mapNotNull null
                val trend = obj["trend"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                buildJsonObject {
                    put("label", label.take(48))
                    put("value", value.take(64))
                    trend?.let { put("trend", it.take(32)) }
                }
            }.take(8)
            val columns = (args["columns"] as? JsonArray).orEmpty()
                .mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty)?.take(48) }
                .take(6)
            val rows = (args["rows"] as? JsonArray).orEmpty().mapNotNull { rowEl ->
                val arr = rowEl as? JsonArray ?: return@mapNotNull null
                buildJsonArray {
                    arr.take(6).forEach { cell ->
                        add(JsonPrimitive(cell.jsonPrimitive.contentOrNull?.trim().orEmpty().take(120)))
                    }
                }
            }.take(20)
            val kvItems = (args["items"] as? JsonArray).orEmpty().mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val k = obj["key"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val v = obj["value"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (k.isEmpty() || v.isEmpty()) return@mapNotNull null
                buildJsonObject {
                    put("key", k.take(48))
                    put("value", v.take(160))
                }
            }.take(16)
            val actions = (args["actions"] as? JsonArray).orEmpty()
                .mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty)?.take(40) }
                .distinct()
                .take(6)

            val hasPrimaryBody = when (kind) {
                "metrics" -> metrics.isNotEmpty()
                "table" -> columns.isNotEmpty() || rows.isNotEmpty()
                "kv" -> kvItems.isNotEmpty()
                "actions" -> actions.isNotEmpty()
                else -> false
            }
            if (!hasPrimaryBody && actions.isEmpty()) {
                return@PluginTool PluginToolOutput(false, "show-view($kind) is missing the corresponding data items or quick action list")
            }

            val normalized = buildJsonObject {
                put("title", title.take(120))
                subtitle?.let { put("subtitle", it.take(240)) }
                put("kind", kind)
                if (metrics.isNotEmpty()) put("metrics", JsonArray(metrics))
                if (columns.isNotEmpty()) {
                    put("columns", buildJsonArray { columns.forEach { add(JsonPrimitive(it)) } })
                }
                if (rows.isNotEmpty()) put("rows", JsonArray(rows))
                if (kvItems.isNotEmpty()) put("items", JsonArray(kvItems))
                if (actions.isNotEmpty()) {
                    put("actions", buildJsonArray { actions.forEach { add(JsonPrimitive(it)) } })
                }
            }
            val block = "$TAIXU_VIEW_FENCE_OPEN\n$normalized\n```"
            PluginToolOutput(
                true,
                "✅ Rich view card \"$title\" attached to the current message (the UI renders it automatically; give a concise conclusion directly in the message body, no need to paste the JSON again):\n$block",
            )
        },
    )
}

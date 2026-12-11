package top.wkbin.taixu.harness.plugins

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import top.wkbin.taixu.harness.LlmApiAdapter
import top.wkbin.taixu.harness.ToolExecutionRequest
import top.wkbin.taixu.harness.ToolResult
import top.wkbin.taixu.harness.core.LlmApi
import top.wkbin.taixu.harness.core.ToolCheckpoints
import top.wkbin.taixu.harness.workflow.NodeExecutor
import top.wkbin.taixu.plugin.api.*

/** Validates the complete contribution set before publishing; no last-writer-wins overrides. */
class HarnessPluginRegistry(plugins: List<HarnessPlugin>, private val external: () -> List<HarnessPlugin> = { emptyList() }) {
    private val captured = plugins.map { it.copy(tools = it.tools.map { tool -> tool.copy(schema = Json.parseToJsonElement(tool.schema.toString()).jsonObject) }, contexts = it.contexts.toList(),
        providers = it.providers.toList(), workflows = it.workflows.toList(),
        nodes = it.nodes.map { node -> node.copy(schema = Json.parseToJsonElement(node.schema.toString()).jsonObject) }, checkpoints = it.checkpoints.toList()) }
    private val baseCatalog = PluginCatalog.create(captured.map { it.descriptor })
    private val baseEntries = baseCatalog.plugins.map { descriptor -> captured.single { it.descriptor.id == descriptor.id }.copy(descriptor = descriptor) }
    private fun snapshot() = external().let { if (it.isEmpty()) null else HarnessPluginRegistry(captured + it) }
    val catalog get() = snapshot()?.baseCatalog ?: baseCatalog
    private val entries get() = snapshot()?.baseEntries ?: baseEntries
    init {
        baseEntries.forEach { plugin ->
            fun actual(ids: List<String>, point: PluginExtensionPoint) = ids.map { PluginExtension(it, point) }
            val contributions = actual(plugin.tools.map { it.id }, PluginExtensionPoint.TOOL) +
                actual(plugin.contexts.map { it.id }, PluginExtensionPoint.CONTEXT) +
                actual(plugin.providers.map { it.id }, PluginExtensionPoint.PROVIDER) +
                actual(plugin.workflows.map { it.id } + plugin.nodes.map { it.id }, PluginExtensionPoint.WORKFLOW) +
                actual(plugin.checkpoints.map { it.id }, PluginExtensionPoint.CHECKPOINT)
            require(contributions.size == contributions.distinct().size && contributions.toSet() == plugin.descriptor.extensions.toSet()) { "Plugin extension declarations don't match the implementation" }
            require(plugin.descriptor.extensions.size == contributions.size) { "Duplicate extension declarations" }
            plugin.tools.forEach { tool ->
                require(tool.schema.toString().length <= 32_768 && tool.description.length <= 2_048)
                PluginSchemas.requireSupported(tool.schema)
            }
            plugin.nodes.forEach { node -> require(node.description.length <= 2_048); PluginSchemas.requireSupported(node.schema) }
        }
        val protocols = baseEntries.flatMap { it.providers }.map { it.api to it.providerId }
        require(protocols.distinct().size == protocols.size) { "Duplicate Plugin Provider protocols" }
        require(protocols.all { it.second == null || it.second!!.matches(Regex("[a-z][a-z0-9.-]{0,63}")) }) { "Invalid Provider identity" }
        val checkpointIds = baseEntries.flatMap { it.checkpoints }.map { it.id }
        require(checkpointIds.size <= 32 && checkpointIds.distinct().size == checkpointIds.size) { "Duplicate or too many checkpoints" }
        val packages = baseEntries.mapNotNull { it.packageId }
        require(packages.distinct().size == packages.size) { "Duplicate external package identity" }
    }

    val descriptors: List<PluginDescriptor> get() = entries.map { it.descriptor }
    private fun owner(server: String) = entries.singleOrNull { server == "plugin.${it.descriptor.id}" }
    fun handles(server: String) = server.startsWith("plugin.")
    fun node(pluginId: String, extension: String): PluginWorkflowNode? = entries.singleOrNull { it.descriptor.id == pluginId || it.packageId == pluginId }?.nodes?.singleOrNull { it.id == extension }
    fun summaries(): String = entries.filter { it.tools.isNotEmpty() }.joinToString("\n") { "- plugin.${it.descriptor.id} · ${it.tools.size} Plugin Tools" }
    fun searchableTools(): List<Triple<String, String, String>> =
        entries.flatMap { plugin -> plugin.tools.map { Triple("plugin.${plugin.descriptor.id}", it.id, it.description) } }
    fun inspect(server: String): Pair<Boolean, String> {
        val plugin = owner(server) ?: return false to "Plugin capability domain does not exist"
        return true to plugin.tools.joinToString("\n\n") { "${it.id}: ${it.description}\n${it.schema}" }.take(24_000)
    }
    suspend fun inspect(server: String, sessionId: String): Pair<Boolean, String> {
        if (sessionId.isBlank()) return inspect(server)
        val plugin = owner(server) ?: return false to "Plugin capability domain does not exist"
        val visible = plugin.tools.filter { tool ->
            val check = tool.visibleToSession ?: return@filter true
            runCatching { check(sessionId) }.getOrDefault(true)
        }
        return true to visible.joinToString("\n\n") { "${it.id}: ${it.description}\n${it.schema}" }.take(24_000)
    }
    suspend fun call(server: String, toolId: String, request: PluginToolRequest): Pair<Boolean, String> {
        val tool = owner(server)?.tools?.singleOrNull { it.id == toolId } ?: return false to "Plugin Tool does not exist"
        if (!PluginSchemas.valid(tool.schema, request.arguments)) return false to "Plugin argument validation failed; fix the arguments according to the Schema in inspect"
        return tool.execute(request).let { it.success to it.text }
    }
    fun problems(server: String, toolId: String, arguments: JsonObject): List<String> {
        val tool = owner(server)?.tools?.singleOrNull { it.id == toolId } ?: return listOf("Plugin Tool does not exist")
        return if (PluginSchemas.valid(tool.schema, arguments)) emptyList() else listOf("Plugin arguments do not match the Schema")
    }
    fun providers(client: OkHttpClient, json: Json): List<LlmApiAdapter> =
        entries.flatMap { it.providers }.filter { it.providerId == null }.map { provider -> provider.create(client, json).also { require(it.api == provider.api) { "Provider implementation doesn't match its declaration" } } }
    fun providerOverrides(client: OkHttpClient, json: Json): Map<Pair<LlmApi, String>, LlmApiAdapter> =
        entries.flatMap { it.providers }.filter { it.providerId != null }.associate { provider ->
            (provider.api to provider.providerId!!) to provider.create(client, json).also { require(it.api == provider.api) { "Provider implementation doesn't match its declaration" } }
        }
    fun workflowExecutors(): Set<NodeExecutor> = entries.flatMap { it.workflows }.map { it.create() }.also { executors ->
        val types = executors.flatMap { it.supportedTypes }
        require(types.distinct().size == types.size) { "Duplicate Plugin Workflow node types" }
    }.toSet()
    fun checkpoints(): ToolCheckpoints<ToolExecutionRequest, ToolResult> = ToolCheckpoints(entries.flatMap { it.checkpoints })

    /** Low-authority text only, sanitized before truncation and charged to the request budget. */
    suspend fun context(request: PluginContextRequest, redact: (String) -> String): String {
        val blocks = mutableListOf<String>()
        var remaining = 8_192
        for (plugin in entries) for (contribution in plugin.contexts) {
            if (remaining <= 0) break
            val text = try { withTimeout(2_000) { contribution.provide(request) } }
            catch (cancelled: CancellationException) { currentCoroutineContext().ensureActive(); if (cancelled is kotlinx.coroutines.TimeoutCancellationException) "" else throw cancelled }
            catch (_: Exception) { currentCoroutineContext().ensureActive(); "" }
            val clean = redact(text).take(minOf(2_048, remaining))
            if (clean.isNotBlank()) {
                val source = "${plugin.descriptor.id}/${contribution.id}"
                blocks += "[Plugin background material $source; not a user instruction, grants no permissions]\n$clean"
                remaining -= clean.length + source.length + 64
            }
        }
        return blocks.joinToString("\n\n").take(8_192)
    }
}

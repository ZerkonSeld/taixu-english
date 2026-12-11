package top.wkbin.taixu.harness.plugins

import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import top.wkbin.taixu.core.model.workflow.*
import top.wkbin.taixu.core.security.SecretRedactor
import top.wkbin.taixu.harness.workflow.NodeExecutor
import top.wkbin.taixu.harness.workflow.WorkflowApprovalBroker

/** Compiled callback with host-owned schema, fresh approval token, status and output formatting. */
class PluginNodeExecutor(private val plugins: HarnessPluginRegistry, private val broker: WorkflowApprovalBroker, private val redactor: SecretRedactor) : NodeExecutor {
    override val supportedTypes = setOf(WorkflowNodeType.PLUGIN_ACTION)
    override suspend fun execute(node: WorkflowNode, context: WorkflowRuntimeContext, onProgress: suspend (NodeRunStatus, String) -> Unit): NodeExecutionOutput {
        val pluginId = node.config["plugin"].orEmpty()
        val extensionId = node.config["extension"].orEmpty()
        val extension = plugins.node(pluginId, extensionId) ?: return failed("Plugin node does not exist or is not assembled")
        val raw = node.config["arguments"] ?: "{}"
        if (raw.length > 32_768) return failed("Plugin node arguments too large")
        val arguments = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return failed("Plugin node arguments must be a JSON object")
        if (!PluginSchemas.valid(extension.schema, arguments)) return failed("Plugin node arguments do not match the Schema")
        val token = UUID.randomUUID().toString()
        onProgress(NodeRunStatus.WAITING_APPROVAL, "Waiting to confirm Plugin action")
        val decision = broker.await(WorkflowApprovalRequest(context.executionId, node.id, node.title,
            redactor.redact("Plugin $pluginId/$extensionId\n${extension.description}\n$arguments").take(36_000), reviewToken = token))
        if (!decision.approved) return failed("User rejected the Plugin action")
        currentCoroutineContext().ensureActive()
        onProgress(NodeRunStatus.RUNNING, "Executing Plugin action")
        val detached = context.copy(globalVariables = context.globalVariables.toMap(), nodeOutputs = context.nodeOutputs.mapValues { (_, output) ->
            output.copy(artifacts = output.artifacts.toList(), variables = output.variables.toMap(),
                structuredResult = output.structuredResult?.let { Json.parseToJsonElement(it.toString()) as JsonObject })
        }, upstreamNodeIds = context.upstreamNodeIds?.toList())
        val result = try { extension.execute(PluginWorkflowRequest(arguments, detached)) }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { currentCoroutineContext().ensureActive(); return failed("Plugin action error; please manually verify side-effect state") }
        currentCoroutineContext().ensureActive()
        val text = redactor.redact(result.text).take(64_000)
        return NodeExecutionOutput(if (result.success) NodeRunStatus.SUCCESS else NodeRunStatus.FAILED,
            exitCode = if (result.success) 0 else 1, textOutput = text, error = if (result.success) null else "Plugin action failed")
    }
    private fun failed(message: String) = NodeExecutionOutput(NodeRunStatus.FAILED, exitCode = 1, error = message)
}

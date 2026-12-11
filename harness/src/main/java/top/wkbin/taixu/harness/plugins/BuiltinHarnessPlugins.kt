package top.wkbin.taixu.harness.plugins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.harness.ChatApi
import top.wkbin.taixu.harness.ResponsesApi
import top.wkbin.taixu.harness.AnthropicApi
import top.wkbin.taixu.harness.core.LlmApi
import top.wkbin.taixu.harness.workflow.DelayNodeExecutor
import top.wkbin.taixu.plugin.api.*

/** Real built-ins exercise the same registration path as compiled third-party contributions. */
fun builtinHarnessPlugins(): List<HarnessPlugin> = listOf(HarnessPlugin(
    descriptor = PluginDescriptor("taixu.harness", "1.0.0", extensions = listOf(
        PluginExtension("runtime-facts", PluginExtensionPoint.TOOL),
        PluginExtension("chat", PluginExtensionPoint.PROVIDER),
        PluginExtension("responses", PluginExtensionPoint.PROVIDER),
        PluginExtension("anthropic", PluginExtensionPoint.PROVIDER),
        PluginExtension("delay", PluginExtensionPoint.WORKFLOW),
        PluginExtension("text-result", PluginExtensionPoint.WORKFLOW),
    )),
    tools = listOf(PluginTool("runtime-facts", "View the Plugin SDK and extension scope; does not execute commands.",
        Json.parseToJsonElement("""{"type":"object","properties":{},"additionalProperties":false}""").jsonObject,
    ) { PluginToolOutput(true, "Plugin SDK 1; compile-time Tools, background materials, Provider protocol and Workflow executor extensions are assembled.") }),
    providers = listOf(
        PluginProvider("chat", LlmApi.OPENAI_COMPLETIONS) { client, json -> ChatApi(client, json) },
        PluginProvider("responses", LlmApi.OPENAI_RESPONSES) { client, json -> ResponsesApi(client, json) },
        PluginProvider("anthropic", LlmApi.ANTHROPIC_MESSAGES) { client, json -> AnthropicApi(client, json) },
    ),
    workflows = listOf(PluginWorkflow("delay") { DelayNodeExecutor() }),
    nodes = listOf(PluginWorkflowNode("text-result", "Output the specified text as the node result.",
        Json.parseToJsonElement("""{"type":"object","properties":{"text":{"type":"string"}},"required":["text"],"additionalProperties":false}""").jsonObject,
    ) { request -> PluginToolOutput(true, request.arguments.getValue("text").jsonPrimitive.content) }),
))

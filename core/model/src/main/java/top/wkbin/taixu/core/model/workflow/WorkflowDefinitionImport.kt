package top.wkbin.taixu.core.model.workflow

import java.util.UUID
import kotlinx.serialization.json.Json

/** Definition-only import. Runtime snapshots and automatic trigger bindings are never imported. */
object WorkflowDefinitionImport {
    const val MAX_CHARACTERS = 524_288
    private val json = Json

    fun parse(raw: String): WorkflowDefinition {
        require(raw.length <= MAX_CHARACTERS) { "Workflow JSON allows at most 524288 characters" }
        require(raw.isNotBlank()) { "Please paste the complete workflow JSON" }
        var depth = 0
        var quoted = false
        var escaped = false
        raw.forEach { char ->
            if (quoted) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> quoted = false
                }
            } else when (char) {
                '"' -> quoted = true
                '{', '[' -> { depth++; require(depth <= 32) { "Workflow JSON nesting exceeds 32 levels" } }
                '}', ']' -> depth--
            }
        }
        val definition = try { json.decodeFromString<WorkflowDefinition>(raw) } catch (error: Exception) {
            throw IllegalArgumentException("Cannot parse workflow JSON, please check field names, node types and string config values", error)
        }
        return normalized(definition)
    }

    fun fresh(definition: WorkflowDefinition): WorkflowDefinition = normalized(definition).copy(id = "workflow_${UUID.randomUUID()}")

    internal fun normalized(definition: WorkflowDefinition): WorkflowDefinition {
        require(definition.nodes.size <= 256 && definition.edges.size <= 1024) { "A workflow allows at most 256 nodes and 1024 connections" }
        val manual = definition.copy(isBuiltin = false, trigger = WorkflowTrigger.Manual(), createdAt = 0L, updatedAt = 0L)
        val issues = WorkflowValidator.validate(manual)
        require(issues.isEmpty()) { issues.take(5).joinToString { it.message } }
        return manual
    }
}

package top.wkbin.taixu.harness

import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.BuildScriptEntity
import top.wkbin.taixu.core.database.BuildScriptRepository
import top.wkbin.taixu.harness.environment.LocalExecutionBuildBindings
import top.wkbin.taixu.harness.environment.SessionExecutionEnvironments
import kotlinx.coroutines.CancellationException

/** Controlled Harness API for reusable workshop scripts. */
class BuildScriptToolExecutor(
    private val repository: BuildScriptRepository,
    private val environments: SessionExecutionEnvironments? = null,
) {
    suspend fun execute(args: JsonObject, workspace: String, sessionId: String = ""): Pair<Boolean, String> {
        val action = args.string("action").trim().lowercase()
        return when (action) {
            "list" -> {
                val scripts = repository.listScripts()
                true to if (scripts.isEmpty()) "No build scripts yet" else scripts.joinToString("\n") {
                    "${it.id}\t[${it.projectType}]\t${it.name}\t${it.description.ifBlank { "No description" }}${if (it.isBuiltin) "\t[builtin]" else ""}"
                }
            }
            "get" -> {
                val id = args.string("id")
                if (id.isBlank()) return false to "Missing argument: id"
                val script = repository.findScript(id) ?: return false to "Build script not found: $id"
                true to "id: ${script.id}\nname: ${script.name}\nproject_type: ${script.projectType}\ndescription: ${script.description}\n--- script ---\n${script.content}"
            }
            "create", "update" -> {
                val id = args.string("id")
                if (action == "update" && id.isBlank()) return false to "Missing argument: id"
                val old = if (action == "update") repository.findScript(id) ?: return false to "Build script not found: $id" else null
                val name = args.string("name").ifBlank { old?.name.orEmpty() }
                val type = args.string("project_type").ifBlank { old?.projectType.orEmpty() }.trim().uppercase()
                val content = args.string("content").ifBlank { old?.content.orEmpty() }
                if (name.isBlank()) return false to "name must not be empty"
                if (type !in setOf("ANDROID", "FLUTTER")) return false to "project_type must be android or flutter"
                if (content.isBlank() || content.length > 200_000) return false to "content must not be empty and must not exceed 200 KB"
                if (!content.lineSequence().firstOrNull().orEmpty().contains("sh")) return false to "The first line of the script must declare a shell (e.g. #!/bin/sh)"
                val now = System.currentTimeMillis()
                val saved = BuildScriptEntity(
                    id = old?.id ?: UUID.randomUUID().toString(),
                    name = name.trim(),
                    description = args.string("description").ifBlank { old?.description.orEmpty() }.trim(),
                    projectType = type,
                    content = content.removePrefix("\uFEFF").replace("\r\n", "\n"),
                    isBuiltin = old?.isBuiltin ?: false,
                    createdAt = old?.createdAt ?: now,
                    updatedAt = now,
                )
                repository.upsertScript(saved)
                true to "${if (old == null) "Created" else "Updated"} build script: ${saved.name} (${saved.id})"
            }
            "delete" -> {
                val id = args.string("id")
                if (id.isBlank()) return false to "Missing argument: id"
                if (repository.deleteScript(id)) true to "Deleted the build script and its project mounts" else false to "Built-in scripts can't be deleted, or the script doesn't exist"
            }
            "bind" -> {
                val project = resolveProject(args, workspace)
                if (project.isBlank()) return false to "project must not be empty, and the current session has no Workspace"
                val id = args.string("id")
                if (id.isBlank()) return false to "Missing argument: id"
                if (repository.findScript(id) == null) return false to "Build script not found: $id"
                val bindings = bindingsFor(sessionId, workspace) ?: return false to "The current execution environment does not yet provide a project build script mount adapter"
                runCatching {
                    bindings.bind(project, id)
                }.fold(
                    onSuccess = { true to "Mounted project $project to build script $id" },
                    onFailure = { if (it is CancellationException) throw it; false to (it.message ?: "Mount failed") },
                )
            }
            "unbind" -> {
                val project = resolveProject(args, workspace)
                if (project.isBlank()) return false to "project must not be empty, and the current session has no Workspace"
                val bindings = bindingsFor(sessionId, workspace) ?: return false to "The current execution environment does not yet provide a project build script mount adapter"
                bindings.unbind(project)
                true to "Project $project has been restored to the standard build flow"
            }
            else -> false to "Unknown action: $action"
        }
    }

    private suspend fun bindingsFor(session: String, workspace: String) =
        if (environments != null) environments.environment(session, workspace).buildBindings
        else LocalExecutionBuildBindings(repository)

    private fun resolveProject(args: JsonObject, workspace: String): String =
        args.string("project").ifBlank { workspace.trim().trimEnd('/').substringAfterLast('/') }

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.content.orEmpty()
}

package top.wkbin.taixu.core.database

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import top.wkbin.taixu.core.model.QuickPhrase

/** Encrypted diagnostics archive. Blocking operations must run off the UI/request thread. */
interface RequestDiagnosticsRepository {
    fun read(): String?
    fun write(redactedArchive: String)
}
interface HarnessSessionRepository {
    suspend fun bindExecutionTarget(id: String, target: String): String? {
        val session = findById(id) ?: return null
        session.executionTargetJson?.takeUnless { it == "unbound" }?.let { return it }
        upsert(session.copy(executionTargetJson = target))
        return target
    }
    fun observeAll(): Flow<List<HarnessSessionEntity>>
    suspend fun findById(id: String): HarnessSessionEntity?
    suspend fun upsert(session: HarnessSessionEntity)
    suspend fun touch(id: String, updatedAt: Long)
    suspend fun rename(id: String, title: String, updatedAt: Long)
    suspend fun setApprovalMode(id: String, approvalMode: String, updatedAt: Long)
    suspend fun setApprovalModeForAll(approvalMode: String, updatedAt: Long)
    suspend fun setRunMode(id: String, runMode: String, updatedAt: Long)
    suspend fun setModelSelection(id: String, modelId: String?, modelVariant: String?, updatedAt: Long)
    suspend fun setPinned(id: String, pinnedAt: Long)
    suspend fun deleteSession(id: String)
    suspend fun countInRange(start: Long?, end: Long?): Int
    suspend fun listAll(): List<HarnessSessionEntity>
}

interface WorkspaceRepository {
    fun observeAll(): Flow<List<WorkspaceEntity>>
    suspend fun listAll(): List<WorkspaceEntity>
    suspend fun findByName(name: String): WorkspaceEntity?
    suspend fun upsert(workspace: WorkspaceEntity)
    suspend fun delete(name: String)
}

interface TerminalSessionRepository {
    fun observeAll(): Flow<List<TerminalSessionEntity>>
    suspend fun listAll(): List<TerminalSessionEntity>
    suspend fun nextOrder(): Int
    suspend fun upsert(session: TerminalSessionEntity)
    suspend fun delete(id: String)
    suspend fun deleteAll()
}

/** Persistence boundary for the privileged Android application inventory. */
interface AndroidAppRepository {
    fun observeAll(): Flow<List<AndroidAppEntity>>
    suspend fun findByPackageName(packageName: String): AndroidAppEntity?
    suspend fun search(query: String, limit: Int = 100): List<AndroidAppEntity>
    suspend fun count(): Int
    suspend fun reconcile(apps: List<AndroidAppEntity>)
}

interface BuildScriptRepository {
    fun observeScripts(): Flow<List<BuildScriptEntity>>
    fun observeBindings(): Flow<List<ProjectBuildScriptBindingEntity>>
    suspend fun listScripts(): List<BuildScriptEntity>
    suspend fun findScript(id: String): BuildScriptEntity?
    suspend fun findBinding(projectName: String): ProjectBuildScriptBindingEntity?
    suspend fun resolvedScript(projectName: String): BuildScriptEntity?
    suspend fun upsertScript(script: BuildScriptEntity)
    suspend fun deleteScript(id: String): Boolean
    suspend fun bind(projectName: String, scriptId: String)
    suspend fun unbind(projectName: String)
    suspend fun ensureBuiltinScripts(androidScript: String = "", flutterScript: String = "")
}

class RoomBuildScriptRepository(
    private val dao: BuildScriptDao,
) : BuildScriptRepository {
    override fun observeScripts() = dao.observeScripts()
    override fun observeBindings() = dao.observeBindings()
    override suspend fun listScripts(): List<BuildScriptEntity> {
        val scripts = dao.listScripts()
        if (scripts.isEmpty()) {
            ensureBuiltinScripts()
            return dao.listScripts()
        }
        return scripts
    }
    override suspend fun findScript(id: String): BuildScriptEntity? {
        val script = dao.findScript(id)
        if (script == null && (id == "builtin-android" || id == "builtin-flutter")) {
            ensureBuiltinScripts()
            return dao.findScript(id)
        }
        return script
    }
    override suspend fun findBinding(projectName: String) = dao.findBinding(projectName)
    override suspend fun resolvedScript(projectName: String): BuildScriptEntity? = dao.findBinding(projectName)?.let { findScript(it.scriptId) }
    override suspend fun upsertScript(script: BuildScriptEntity) = dao.upsertScript(script)
    override suspend fun deleteScript(id: String) = dao.deleteScriptAndBindings(id)
    override suspend fun bind(projectName: String, scriptId: String) {
        requireNotNull(findScript(scriptId)) { "Build script does not exist: $scriptId" }
        dao.upsertBinding(ProjectBuildScriptBindingEntity(projectName, scriptId, System.currentTimeMillis()))
    }
    override suspend fun unbind(projectName: String) = dao.deleteBinding(projectName)

    override suspend fun ensureBuiltinScripts(androidScript: String, flutterScript: String) {
        val now = System.currentTimeMillis()
        val existing = dao.listScripts().associateBy { it.id }
        val builtins = listOf(
            BuildScriptEntity(
                id = "builtin-android",
                name = "Standard Android",
                description = "TaiXu built-in Android build script; copy it to adapt to older or newer dependencies.",
                projectType = "ANDROID",
                content = androidScript.ifBlank { DEFAULT_BUILTIN_ANDROID_SCRIPT },
                isBuiltin = true,
                createdAt = now,
                updatedAt = now,
            ),
            BuildScriptEntity(
                id = "builtin-flutter",
                name = "Standard Flutter",
                description = "TaiXu built-in Flutter APK build script; copy it to customize.",
                projectType = "FLUTTER",
                content = flutterScript.ifBlank { DEFAULT_BUILTIN_FLUTTER_SCRIPT },
                isBuiltin = true,
                createdAt = now,
                updatedAt = now,
            ),
        )
        builtins.forEach { builtin ->
            val old = existing[builtin.id]
            if (old == null) {
                dao.upsertScript(builtin)
            } else if (old.isBuiltin && isLegacyBrokenStub(old.content)) {
                dao.upsertScript(old.copy(content = builtin.content, updatedAt = now))
            }
        }
    }

    private fun isLegacyBrokenStub(content: String): Boolean =
        content.contains("elif [ -x /opt/taixu/bin/gradle ]; then") ||
            (content.contains("TARGET=\"\${2:-apk --debug}\"") && content.contains("flutter pub get"))

    companion object {
        const val DEFAULT_BUILTIN_ANDROID_SCRIPT =
            "#!/bin/sh\n# TaiXu standard Android build script entry\n# By default dispatches /opt/taixu/scripts/taixu-build.sh for full environment loading, AAPT2 architecture alignment and Gradle compilation\nset -eu\n\nPROJECT_DIR=\"\${1:-.}\"\nTASK=\"\${2:-assembleDebug}\"\n\nexec /bin/sh /opt/taixu/scripts/taixu-build.sh android \"\$PROJECT_DIR\" \"\$TASK\"\n"

        const val DEFAULT_BUILTIN_FLUTTER_SCRIPT =
            "#!/bin/sh\n# TaiXu standard Flutter build script entry\n# By default dispatches /opt/taixu/scripts/taixu-build.sh for full cross-platform toolchain checks and Flutter APK build\nset -eu\n\nPROJECT_DIR=\"\${1:-.}\"\nTARGET=\"\${2:-apk --debug --target-platform android-arm64}\"\n\nexec /bin/sh /opt/taixu/scripts/taixu-build.sh flutter \"\$PROJECT_DIR\" \$TARGET\n"
    }
}

class RoomAndroidAppRepository(private val dao: AndroidAppDao) : AndroidAppRepository {
    override fun observeAll() = dao.observeAll()
    override suspend fun findByPackageName(packageName: String) = dao.findByPackageName(packageName)
    override suspend fun search(query: String, limit: Int) = dao.search(likePattern(query), limit)
    override suspend fun count() = dao.count()
    override suspend fun reconcile(apps: List<AndroidAppEntity>) = dao.reconcile(apps)
}

interface AgentContextRepository {
    suspend fun saveMemory(memory: AgentMemoryEntity)
    suspend fun getMemoryById(id: String): AgentMemoryEntity?
    suspend fun getMemoryByKey(key: String, scope: String, ownerId: String): AgentMemoryEntity?
    suspend fun getMemoryBySubjectKey(subjectKey: String, scope: String, ownerId: String): AgentMemoryEntity?
    suspend fun getMemoriesForContext(projectOwnerId: String, sessionId: String, limit: Int = 100): List<AgentMemoryEntity>
    suspend fun countMemories(scope: String, ownerId: String): Int
    fun observeAllMemories(): Flow<List<AgentMemoryEntity>>
    suspend fun searchMemories(query: String, projectOwnerId: String, sessionId: String, limit: Int = 50): List<AgentMemoryEntity>
    suspend fun getPinnedMemories(projectOwnerId: String, sessionId: String): List<AgentMemoryEntity>
    suspend fun getFreshMemories(projectOwnerId: String, sessionId: String, pinned: Boolean, now: Long, limit: Int = 100): List<AgentMemoryEntity>
    suspend fun touchMemory(id: String, now: Long)
    suspend fun deleteMemoryById(id: String)
    suspend fun deleteMemoryByKey(key: String, scope: String, ownerId: String)
    suspend fun savePlan(plan: AgentPlanEntity)
    suspend fun getPlanBySession(sessionId: String): AgentPlanEntity?
    suspend fun getActivePlan(sessionId: String): AgentPlanEntity?
    suspend fun deletePlanBySession(sessionId: String)
    suspend fun saveScratchpad(scratchpad: AgentScratchpadEntity)
    suspend fun getScratchpad(sessionId: String, key: String): AgentScratchpadEntity?
    suspend fun listScratchpads(sessionId: String): List<AgentScratchpadEntity>
    suspend fun deleteScratchpad(sessionId: String, key: String)
    suspend fun clearScratchpads(sessionId: String)
}

class RoomWorkspaceRepository(private val dao: WorkspaceDao) : WorkspaceRepository {
    override fun observeAll() = dao.observeAll()
    override suspend fun listAll() = dao.listAll()
    override suspend fun findByName(name: String) = dao.findByName(name)
    override suspend fun upsert(workspace: WorkspaceEntity) = dao.upsert(workspace)
    override suspend fun delete(name: String) = dao.delete(name)
}

class RoomAgentContextRepository(private val dao: AgentContextDao) : AgentContextRepository {
    override suspend fun saveMemory(memory: AgentMemoryEntity) = dao.saveMemory(memory)
    override suspend fun getMemoryById(id: String) = dao.getMemoryById(id)
    override suspend fun getMemoryByKey(key: String, scope: String, ownerId: String) = dao.getMemoryByKey(key, scope, ownerId)
    override suspend fun getMemoryBySubjectKey(subjectKey: String, scope: String, ownerId: String) =
        dao.getMemoryBySubjectKey(subjectKey, scope, ownerId)
    override suspend fun getMemoriesForContext(projectOwnerId: String, sessionId: String, limit: Int) =
        dao.getMemoriesForContext(projectOwnerId, sessionId, limit)
    override suspend fun countMemories(scope: String, ownerId: String) = dao.countMemories(scope, ownerId)
    override fun observeAllMemories() = dao.observeAllMemories()
    override suspend fun searchMemories(query: String, projectOwnerId: String, sessionId: String, limit: Int) =
        dao.searchMemories(likePattern(query), projectOwnerId, sessionId, limit)
    override suspend fun getPinnedMemories(projectOwnerId: String, sessionId: String) =
        dao.getPinnedMemories(projectOwnerId, sessionId)
    override suspend fun getFreshMemories(projectOwnerId: String, sessionId: String, pinned: Boolean, now: Long, limit: Int) =
        dao.getFreshMemories(projectOwnerId, sessionId, pinned, now, limit)
    override suspend fun touchMemory(id: String, now: Long) = dao.touchMemory(id, now)
    override suspend fun deleteMemoryById(id: String) = dao.deleteMemoryById(id)
    override suspend fun deleteMemoryByKey(key: String, scope: String, ownerId: String) = dao.deleteMemoryByKey(key, scope, ownerId)
    override suspend fun savePlan(plan: AgentPlanEntity) = dao.savePlan(plan)
    override suspend fun getPlanBySession(sessionId: String) = dao.getPlanBySession(sessionId)
    override suspend fun getActivePlan(sessionId: String) = dao.getActivePlan(sessionId)
    override suspend fun deletePlanBySession(sessionId: String) = dao.deletePlanBySession(sessionId)
    override suspend fun saveScratchpad(scratchpad: AgentScratchpadEntity) = dao.saveScratchpad(scratchpad)
    override suspend fun getScratchpad(sessionId: String, key: String) = dao.getScratchpad(sessionId, key)
    override suspend fun listScratchpads(sessionId: String) = dao.listScratchpads(sessionId)
    override suspend fun deleteScratchpad(sessionId: String, key: String) = dao.deleteScratchpad(sessionId, key)
    override suspend fun clearScratchpads(sessionId: String) = dao.clearScratchpads(sessionId)
}

interface QuickPhraseRepository {
    fun observeAll(): Flow<List<QuickPhrase>>
    suspend fun getAll(): List<QuickPhrase>
    suspend fun findById(id: String): QuickPhrase?
    suspend fun upsert(phrase: QuickPhrase)
    suspend fun setEnabled(id: String, enabled: Boolean)
    suspend fun delete(id: String)
    suspend fun resetToDefault()
    suspend fun ensureInitialized()
}

class RoomQuickPhraseRepository(
    private val dao: QuickPhraseDao,
) : QuickPhraseRepository {
    override fun observeAll(): Flow<List<QuickPhrase>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getAll(): List<QuickPhrase> =
        dao.getAll().map { it.toDomain() }

    override suspend fun findById(id: String): QuickPhrase? =
        dao.findById(id)?.toDomain()

    override suspend fun upsert(phrase: QuickPhrase) =
        dao.upsert(QuickPhraseEntity.fromDomain(phrase))

    override suspend fun setEnabled(id: String, enabled: Boolean) =
        dao.setEnabled(id, enabled)

    override suspend fun delete(id: String) =
        dao.delete(id)

    override suspend fun resetToDefault() {
        // 单事务重置：clearAll 与 upsertAll 分离时，崩溃窗口内自建短语已删、默认未写入
        dao.resetToDefault(defaultQuickPhrases.map { QuickPhraseEntity.fromDomain(it) })
    }

    override suspend fun ensureInitialized() {
        if (dao.count() == 0) {
            dao.upsertAll(defaultQuickPhrases.map { QuickPhraseEntity.fromDomain(it) })
        }
    }

    companion object {
        val defaultQuickPhrases = listOf(
            QuickPhrase(
                id = "builtin_run",
                title = "Run Code",
                content = "/run ",
                description = "Run the current Workspace's entry code (e.g. python main.py / npm start)",
                iconName = "Play",
                targetProjectType = null,
                isEnabled = true,
                sortOrder = 1,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_install",
                title = "Install Dependencies",
                content = "/install ",
                description = "Install system or language dependencies in the Linux Sandbox (apt / pip / npm)",
                iconName = "Package",
                targetProjectType = null,
                isEnabled = true,
                sortOrder = 2,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_init",
                title = "Initialize Project",
                content = "/init ",
                description = "Create a new project skeleton template (Python, Node.js, C/C++, HTML)",
                iconName = "Plus",
                targetProjectType = null,
                isEnabled = true,
                sortOrder = 3,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_git",
                title = "Git Status",
                content = "/git status",
                description = "View status, commit or pull the version control repository",
                iconName = "Code",
                targetProjectType = null,
                isEnabled = true,
                sortOrder = 4,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_test",
                title = "Run Tests",
                content = "/test ",
                description = "Run unit tests and code verification",
                iconName = "Check",
                targetProjectType = null,
                isEnabled = true,
                sortOrder = 5,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_help",
                title = "Environment & Help",
                content = "/help",
                description = "View the current Linux PRoot Sandbox environment and Agent Tool docs",
                iconName = "Alert",
                targetProjectType = null,
                isEnabled = true,
                sortOrder = 6,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_android_check",
                title = "Check Android Project",
                content = "Please check the current Android project structure, Gradle config, Manifest, package name and Build environment; if you find issues, edit the files directly to fix and verify.",
                description = "Check Gradle, Manifest, package name and current Build environment",
                iconName = "Check",
                targetProjectType = "ANDROID",
                isEnabled = true,
                sortOrder = 10,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_android_build",
                title = "Build and Install to Phone",
                content = "Please build the current Android project; on success export the APK to the phone and launch the installer. Prefer the current Workspace's build script and taixu-host install-apk.",
                description = "Build Debug APK, export and launch the phone installer",
                iconName = "Play",
                targetProjectType = "ANDROID",
                isEnabled = true,
                sortOrder = 11,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_android_debug",
                title = "Troubleshoot Android Build",
                content = "Please read the latest Android build log, locate the real error, edit the script or project files directly to fix it, then verify again.",
                description = "Locate Gradle, Kotlin, AAPT2 or install issues",
                iconName = "Alert",
                targetProjectType = "ANDROID",
                isEnabled = true,
                sortOrder = 12,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_flutter_check",
                title = "Check Flutter Project",
                content = "Please check the current Flutter project's pubspec.yaml, Dart entry point and Android Gradle config; fix any issues directly and verify.",
                description = "Check pubspec, Dart entry point and Android Host config",
                iconName = "Check",
                targetProjectType = "FLUTTER",
                isEnabled = true,
                sortOrder = 20,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_flutter_build",
                title = "Build and Install Flutter",
                content = "Please run Flutter dependency checks and a Debug APK build; on success export the APK to the phone and invoke taixu-host install-apk.",
                description = "Fetch dependencies, build APK and launch installer",
                iconName = "Play",
                targetProjectType = "FLUTTER",
                isEnabled = true,
                sortOrder = 21,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_flutter_debug",
                title = "Troubleshoot Flutter Build",
                content = "Please read the latest Flutter build error, locate the root cause in dependencies, Gradle or AAPT2, modify the project directly and verify again.",
                description = "Locate dependency, Gradle or AAPT2 errors",
                iconName = "Alert",
                targetProjectType = "FLUTTER",
                isEnabled = true,
                sortOrder = 22,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_reverse_analyze",
                title = "Analyze APK Project",
                content = "Please read the current reverse-engineering project's apk-info.properties and REVERSE.md, analyze the APK with jadx/apktool and report key findings.",
                description = "Read manifest, DEX, resources and packer/protection signatures",
                iconName = "Search",
                targetProjectType = "REVERSE",
                isEnabled = true,
                sortOrder = 30,
                isBuiltin = true,
            ),
            QuickPhrase(
                id = "builtin_reverse_decode",
                title = "Unpack and Decompile",
                content = "Please safely unpack and decompile the original APK in the current project, keep the original file and write the output to a new output directory.",
                description = "Run the JADX or apktool unpack workflow",
                iconName = "Code",
                targetProjectType = "REVERSE",
                isEnabled = true,
                sortOrder = 31,
                isBuiltin = true,
            ),
        )
    }
}

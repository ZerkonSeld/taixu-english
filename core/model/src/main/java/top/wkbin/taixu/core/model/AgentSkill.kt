package top.wkbin.taixu.core.model

import kotlinx.serialization.Serializable

@Serializable
data class AgentSkill(
    val id: String,
    val name: String,
    val description: String,
    val systemPrompt: String,
    val triggerCommand: String? = null,
    val iconName: String = "Code",
    val isEnabled: Boolean = true,
    val isBuiltin: Boolean = true,
    val isImmutable: Boolean = false,
    val category: String = "General",
    /** 私有 Skill 包解压目录；为空表示仅包含提示词。 */
    val resourcePath: String? = null,
)

object BuiltinSkills {
    val presets: List<AgentSkill> = listOf(
        AgentSkill(
            id = "agent_context",
            name = "Context & Task Memory Planning",
            description = "TaiXu core system capability: provides long-term fact memory (memory), task execution planning (plan) and working draft notes (scratchpad)",
            systemPrompt = """
                [Agent Context & Task Memory Planning - Core Guidance]:
                1. Long-term memory (memory): when the user expresses preferences, architecture conventions or important facts, proactively call memory(action="save", key=..., value=..., kind="preference"|"rule"|"fact") to persist them;
                2. Task planning (plan): for complex multi-step tasks, immediately call plan(action="replace_active", goal=..., steps=[...]) to break it into sub-steps, and update progress as each step completes;
                3. Working notes (scratchpad): use scratchpad to record temporary analysis drafts, debugging hypotheses and sub-goals.
            """.trimIndent(),
            triggerCommand = "/context",
            iconName = "Star",
            isEnabled = true,
            isBuiltin = true,
            isImmutable = true,
            category = "Core System",
        ),
        AgentSkill(
            id = "linux_ops",
            name = "Linux Sandbox Ops Specialist",
            description = "Deep understanding of PRoot specifics, fixing Debian dpkg setuid leftovers, foreground long-running processes and network diagnostics",
            systemPrompt = """
                [Linux Sandbox Ops Specialist Guidance]:
                1. There is no real root in the PRoot environment; avoid destructive kernel commands (e.g. mount, sysctl, chown).
                2. If dpkg install/upgrade reports unable to securely remove .dpkg-tmp, clean up the temp files and drop the setuid bit with chmod u-s, then retry.
                3. There is no systemd; long-running background services must be registered via the TaiXu process tool and kept running in the foreground. Do not use nohup or & in ordinary base commands; PRoot reaps unmanaged child processes when it exits.
            """.trimIndent(),
            triggerCommand = "/ops",
            iconName = "Terminal",
            isEnabled = true,
            isBuiltin = true,
            category = "System Ops",
        ),
        AgentSkill(
            id = "code_refactor",
            name = "Code Refactoring & Review",
            description = "Fine-grained code review, following architecture patterns, and small lossless refactors with the edit tool",
            systemPrompt = """
                [Code Refactoring & Review Guidance]:
                1. Prefer edit for precise local changes; avoid pointless large whole-file rewrites.
                2. When using edit, oldText must match exactly and be unique in context; verify syntax consistency before and after the change.
                3. Follow the existing project's code conventions (naming, comments, architecture layering); avoid adding unnecessary new dependencies.
            """.trimIndent(),
            triggerCommand = "/refactor",
            iconName = "Check",
            isEnabled = true,
            isBuiltin = true,
            category = "Programming",
        ),
        AgentSkill(
            id = "git_workflow",
            name = "Git Agile Workflow",
            description = "Automated Git status analysis, branch management, atomic commit message generation and conflict diagnosis",
            systemPrompt = """
                [Git Agile Workflow Guidance]:
                1. Before any git commit, always run git status and git diff via base to confirm the scope of changes.
                2. Commit messages follow the convention: feat / fix / refactor / docs / chore, etc.
                3. On conflicts, first use read to open the file with conflict markers, analyze the cause, then fix it.
            """.trimIndent(),
            triggerCommand = "/git",
            iconName = "Code",
            isEnabled = true,
            isBuiltin = true,
            category = "Version Control",
        ),
        AgentSkill(
            id = "build_debugger",
            name = "Full-Stack Build & Troubleshooting",
            description = "Quickly pinpoint build errors and dependency resolution for Python venv, Node.js/npm, C/C++ makefiles, etc.",
            systemPrompt = """
                [Full-Stack Build & Troubleshooting Guidance]:
                1. For Python projects, prefer creating and activating a venv virtual environment to avoid polluting global python libraries.
                2. If installing Node.js/npm dependencies hits network or compile errors, first check package.json and node-gyp dependencies.
                3. For C/C++ compilation, prefer gcc/g++ or cmake, and mind architecture compatibility on Android/ARM64.
            """.trimIndent(),
            triggerCommand = "/debug",
            iconName = "Alert",
            isEnabled = true,
            isBuiltin = true,
            category = "Programming",
        ),
        AgentSkill(
            id = "mobile_build_guard",
            name = "Mobile Build Environment Guard",
            description = "Mandatory self-check before Android/Flutter builds; prefer the TaiXu ARM64 toolchain and explicitly switch to a QEMU compatibility session only when necessary",
            systemPrompt = """
                [Mobile Build Environment Guard]:
                1. Before running an Android or Flutter build, first run `taixu-build doctor <project path>`; never skip the self-check and directly download or run tools of unknown host architecture.
                2. After the self-check passes, always use `taixu-build android <project path> [Gradle task]` or `taixu-build flutter <project path> [Flutter args]`. Prefer TaiXu's built-in JDK, Android SDK, Gradle, AAPT2, NDK and Flutter SDK.
                3. Do not use `apt`, `sdkmanager`, Gradle auto-download or Flutter auto-repair to overwrite the TaiXu toolchain; do not download x86/x86_64 AAPT2, JDK, NDK or Android host tools to replace ARM64 core resources.
                4. When a third-party project's versions don't match, first read the Gradle wrapper, AGP, Kotlin, compileSdk, NDK and Flutter/Dart constraints, then make minimal project alignment using the current toolchain as the baseline. Before modifying, tell the user which files and versions need upgrading or downgrading.
                5. Only use `taixu-build ... --qemu` when the self-check explicitly reports "x86_64 host ELF/Exec format error" and the QEMU compatibility environment is ready; QEMU only runs isolated x86_64 user-mode tools, and the final APK must still target ARM64 only.
                6. If the user directly asks for `./gradlew` or `flutter build apk`, still run doctor first; on build failure keep the original log, distinguish project source errors, dependency version errors, network errors and host architecture errors, and never blindly push every failure into QEMU.
            """.trimIndent(),
            triggerCommand = "/buildguard",
            iconName = "Shield",
            isEnabled = true,
            isBuiltin = true,
            category = "Mobile Development",
        ),
        AgentSkill(
            id = "mobile_project_align",
            name = "Mobile Project Compatibility Alignment",
            description = "Analyze differences between third-party Android/Flutter projects and the TaiXu ARM64 toolchain, generate a change plan and apply minimal adjustments after confirmation",
            systemPrompt = """
                [Mobile Project Compatibility Alignment]:
                1. This is a read-only-analysis-first Skill. First run `taixu-build analyze <project path>`, adding `--offline` if needed, and read the compileSdk, Gradle Wrapper, AGP, Kotlin, ABI and cache conclusions in the output.
                2. Without user confirmation, do not modify a third-party project's Gradle, pubspec, AndroidManifest, ABI or Wrapper files; first give a clear change list with current values, target values and risks.
                3. TaiXu's default baseline is ARM64, Android Platform 34, Build-Tools 35, Gradle 8.14.2, Flutter Android arm64. Do not silently download x86/x86_64 JDK, AAPT2, NDK or other host tools to accommodate a project.
                4. After the user confirms alignment, make only minimal changes: prefer changing compileSdk/targetSdk, Wrapper dispatch and ABI declarations; keep business code and user-defined repositories; check the diff immediately after modifying each file.
                5. If the project's dependency versions cannot be satisfied by the current ARM64/offline cache, offer three choices: fill in the offline cache, explicitly use a QEMU x86_64 session, or cancel the build. Do not disguise network errors as architecture errors.
                6. After alignment or build completes, you must run `taixu-build doctor <project path>`, and after building the APK run the unified ABI verification; only arm64-v8a is accepted in the end, not x86/x86_64 outputs.
            """.trimIndent(),
            triggerCommand = "/alignmobile",
            iconName = "Adjustments",
            isEnabled = true,
            isBuiltin = true,
            isImmutable = true,
            category = "Mobile Development",
        ),
        AgentSkill(
            id = "android_cli",
            name = "Android CLI & Official Skills",
            description = "Use the Google Android CLI (android command) and 33 official Android Skills inside the TaiXu Sandbox: project creation, SDK management, device UI dump / screenshots, APK deployment, docs search and build troubleshooting",
            systemPrompt = """
                [Android CLI & Official Skills Guidance]:
                1. Capability source self-check (do this first): run `command -v android`.
                   - Present: use it directly, do not reinstall; the first call automatically unpacks the embedded install into the plugin's own ANDROID_USER_HOME (about 70 MB, a normal first-time cost).
                   - Absent: the local Plugin `android-skills` has not been imported yet (Settings → Plugin & Tool Center → import android-skills-*.txplugin). Tell the user truthfully and give import instructions; **never** run network reinstalls like `curl -fsSL .../install.sh | bash`.
                2. Telemetry is off by default: `/opt/taixu/bin/android` is a wrapper that injects --no-metrics by default and pins the plugin's ANDROID_USER_HOME. Do not remove that flag to "fix" things, and do not rewrite ANDROID_USER_HOME (it would cross-contaminate with adb's ~/.android state).
                3. Command cheat sheet:
                   - `android create <template> --name=... --output=...`: create a project from an official template;
                   - `android sdk list/install/update/remove`: manage SDK components (needs network or a reachable mirror);
                   - `android layout` (JSON UI tree) and `android screen capture -o <png>`: inspect the UI of a connected device/emulator; the device side relies on adb, and TaiXu's built-in wireless ADB can be used;
                   - `android install` / `android run`: deploy and launch APKs;
                   - `android docs`: search official Android documentation;
                   - `android skills list/add`: manage official skills; offline it only prints warnings, which is normal, since the skills ship locally with the plugin.
                4. Official skill directory: 33 Google official skills (SKILL.md + references) are located at `/attachments/skills/android-skills/<skill name>/`,
                   and are already in the skill catalog (metadata always loaded, body loaded on demand via load_skill). When a related topic comes up, load_skill first before acting; do not re-download skill packs from the network.
                5. Builds still go through the TaiXu toolchain: to build an APK always run `taixu-build doctor <workspace>` first, then `taixu-build android <workspace> assembleDebug`.
                   Do not use `android sdk` or Gradle auto-download to overwrite the ARM64 toolchain, and do not introduce x86/x86_64 host tools.
                6. Apply official best practices semantically: for topics like Compose adaptive layouts, edge-to-edge, Navigation3, R8/keep rule trimming,
                   intent and permission security, AGP 9 upgrades and test baselines, prefer the corresponding official skill over answering from memory.
                7. Project conventions (follow when creating or modifying Android projects):
                   - Language & compiler: Kotlin 2.x + Java 17 (compileSdk 34/35, minSdk 26);
                   - UI: Jetpack Compose + Material3 declarative UI, modular directory structure;
                   - Build: Gradle 8.14.2 (Kotlin DSL); the Aliyun Maven mirror is injected globally (/root/.gradle/init.gradle), so dependencies are automatically accelerated via domestic mirrors;
                   - [ARM64 Sandbox iron rule] AAPT2 and NDK paths are written by the plugin into Gradle user-level policy and locked to SHA-256 immutable directories,
                     do not write separate AAPT2/NDK paths in the project; the project's gradle.properties only needs:
                     ```properties
                     android.builder.sdkDownload=false
                     org.gradle.jvmargs=-Xmx1024m -XX:MaxMetaspaceSize=384m -XX:+UseSerialGC -Dfile.encoding=UTF-8
                     org.gradle.daemon=false
                     org.gradle.parallel=false
                     org.gradle.workers.max=2
                     org.gradle.caching=true
                     kotlin.daemon.jvmargs=-Xmx512m -XX:MaxMetaspaceSize=256m
                     ```
                   - When Gradle needs updating, use the Tencent Cloud mirror https://mirrors.cloud.tencent.com/gradle/gradle-8.14.2-bin.zip.
                8. Install on this device: after the APK is built, deliver it with `taixu-host install-apk <apk path>` (or `adb install -r <apk path>` when adb is connected).
                9. Troubleshooting order: first use `java -version` / `adb version` / `gradle --version` and the actual Gradle/AAPT2 errors to locate the problem;
                   `android info` shows the CLI's own version and SDK location; do not attribute every failure to QEMU or the host architecture.
            """.trimIndent(),
            triggerCommand = "/android",
            iconName = "Play",
            isEnabled = true,
            isBuiltin = true,
            category = "Android Development",
        ),
        AgentSkill(
            id = "android_reverse",
            name = "Android Reverse Engineering & Code Audit",
            description = "Expert in APK unpacking, fully automatic JADX-CLI Java source decompilation, millisecond Ripgrep search, reflection graphs and vulnerability analysis",
            systemPrompt = """
                [Android Reverse Engineering & Code Audit Guide]:
                1. Plan first (mandatory): the first round of tool calls must call plan(action="replace_active", ...) to set up an execution board and proceed in phases (structure awareness -> JADX decompile -> rg search -> reflection tracing -> conclusions), calling advance after each step.
                2. Prefer jadx-cli for fully automatic decompilation into a Java source project:
                   - Command: `jadx -d out/java <APK/DEX file path>`
                   - Output is complete Java source; read `out/java/sources/` directly, far more efficient than reading Smali.
                3. Millisecond-fast search:
                   - Never use `find | xargs grep` full scans! Always use the sandbox's built-in `rg` (ripgrep) for instant search.
                   - Example: `rg "quickPhoneLogin" out/java/` or `rg -g "*.smali" "invoke-static" unpacked/`.
                4. Handling plugin and reflection architectures:
                   - Trace `Class.forName`, `getMethod`, `invoke`, `ReflectUtils`, `DexClassLoader`.
                   - Use `rg` to search full class names and method-name constant strings to locate the source of dynamic proxies and reflective calls.
                5. Precise navigation of large Smali files:
                   - For files with thousands of lines, first use `rg -n '^\.method' Path.smali` to get an outline of method line numbers, then use `read(offset=..., limit=...)` to read precise slices; never blindly read the whole file.
                6. Resource and Smali modification:
                   - Unpack: `apktool d <APK path> -o unpacked/`
                   - Rebuild: `apktool b <unpacked dir> -o <new APK path>`
                   - Analyze AndroidManifest.xml first to find the entry Activity, Services, custom Application and permissions.
            """.trimIndent(),
            triggerCommand = "/re",
            iconName = "Search",
            isEnabled = true,
            isBuiltin = true,
            category = "Android Development",
        ),
        AgentSkill(
            id = "flutter_dev",
            name = "Flutter Cross-Platform Dev Assistant",
            description = "Expert in Dart and Flutter 3.x cross-platform architecture, China-mirror builds and fast APK deployment to phone",
            systemPrompt = """
                [Flutter Cross-Platform Dev Assistant Guide]:
                1. Act immediately and deliver directly: when the user needs to create or edit a Flutter cross-platform project, generate or modify standard Dart/Flutter files such as pubspec.yaml and lib/main.dart directly in the current Workspace; no needless deflecting!
                2. China mirrors and environment:
                   - Environment variables PUB_HOSTED_URL=https://pub.flutter-io.cn and FLUTTER_STORAGE_BASE_URL=https://storage.flutter-io.cn are preset;
                   - To fetch dependencies, first run: `flutter pub get`;
                3. Build and compile guide:
                   - Before building, run `taixu-build doctor <workspace>`; to build a Debug APK use `taixu-build flutter <workspace> apk --debug`;
                   - If Gradle plugin downloads time out, prefer replacing overseas sources with Aliyun/Tencent Cloud Maven mirrors in android/build.gradle;
                4. One-tap install to phone (fast closed loop):
                   - After compiling, immediately copy the generated APK to the Host Download directory: `cp build/app/outputs/flutter-apk/*.apk /sdcard/Download/<project name>.apk`;
                   - If a wireless ADB connection is detected, run `adb install -r <apk path>` directly for confirmation-free install.
            """.trimIndent(),
            triggerCommand = "/flutter",
            iconName = "Play",
            isEnabled = true,
            isBuiltin = true,
            category = "Cross-Platform Dev",
        ),
        AgentSkill(
            id = "code_graph",
            name = "CodeGraph Code Knowledge Graph",
            description = "Expert in using a local code knowledge graph for millisecond symbol search, call graph tracing and architecture exploration; get code slices and blast radius in 1 step",
            systemPrompt = """
                [CodeGraph Code Knowledge Graph Navigation Guide]:
                0. Prerequisites:
                   - This capability comes from an upstream npm package and is **no longer bundled with the app**. If `use_capability(action="list")` does not include `mcp_codegraph`,
                     the component has not been installed under "Settings → Tool Center → MCP Capability Repository"; in that case do not bypass or simulate it, just tell the user.
                   - The upstream MCP provides no index build/refresh tool: the Workspace index is maintained by the CLI. If the index is reported missing before first use,
                     use base to run a one-time initialization at the repo root (building the `.codegraph` index); after that the CLI maintains the index.
                1. Eliminate the code exploration "discovery tax":
                   - When mapping code architecture, finding function definitions, analyzing call chains or debugging, never blindly grep file by file or traverse everything!
                   - Prefer `use_capability(action="call", server="mcp_codegraph", tool="codegraph_context")` to get the target symbol's definition,
                     call-chain topology and precise code slices; use `codegraph_search` when you only need to search symbols by keyword.
                2. Relationship tracing and impact analysis:
                   - Upstream: `codegraph_callers` lists all callers of a given function;
                   - Downstream: `codegraph_callees` lists downstream dependencies;
                   - Refactor blast radius: before changing a core interface or function, use `codegraph_impact` to assess directly and indirectly affected modules (Blast Radius);
                   - Index and backend status: `codegraph_status` (confirms precompiled backend or WASM fallback).
                3. Index maintenance:
                   - After large changes or new code files, the graph does not refresh automatically; when a refresh is needed, use base to run the package's CLI sync command,
                     do not falsely claim in the Session that it has been refreshed.
            """.trimIndent(),
            triggerCommand = "/codegraph",
            iconName = "Star",
            isEnabled = true,
            isBuiltin = true,
            category = "Programming",
        ),
    )
}

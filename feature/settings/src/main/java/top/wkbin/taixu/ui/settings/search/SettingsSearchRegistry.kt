package top.wkbin.taixu.ui.settings.search

import top.wkbin.taixu.ui.components.RuntimeIconName

/**
 * 太墟全局功能与细粒度设置选项索引仓库
 * 全面深层收录太墟全系统的每一个子功能、具体配置项、开关与参数，支持多维加权检索与一键直达
 */
object SettingsSearchRegistry {

    /**
     * 热门快捷搜索推荐标签
     */
    val popularTags: List<String> = listOf(
        "Model Profiles",
        "Local LLM",
        "thinking stream translation",
        "SSH service",
        "storage mounts",
        "Terminal customization",
        "theme appearance",
        "battery whitelist",
        "phantom processes",
        "Android SDK",
        "APK signing",
        "MCP Protocol",
        "Workflow",
        "privileged mode",
        "Web collaboration console",
    )

    /**
     * 全局功能及深度子功能全量清单（覆盖所有一级、二级、三级功能及具体参数项）
     */
    val allItems: List<SettingsSearchItem> = listOf(firstResponseTimeoutSearchItem, pluginLibrarySearchItem, chatTopToolbarSearchItem, openSourceLicenseSearchItem) + listOf(
        // ==================== 1. 智能体与 AI 模型生态 ====================
        SettingsSearchItem(
            id = "agent_model_profiles",
            title = "Model profile management",
            subtitle = "Configure API Keys and Model lists for OpenAI, DeepSeek, Claude, Gemini, etc. in one place",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.MODEL_PROFILES,
            icon = RuntimeIconName.Model,
            keywords = listOf("openai", "deepseek", "claude", "gemini", "qwen", "api", "key", "token", "endpoint", "secret key", "model", "moxing", "miyao"),
            badge = "Core",
            breadcrumb = "Agents & AI Models > Model profile management",
        ),
        SettingsSearchItem(
            id = "agent_model_create",
            title = "New Model profile",
            subtitle = "Add a new LLM Provider configuration with custom inference parameters",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.MODEL_EDITOR_NEW,
            icon = RuntimeIconName.Plus,
            keywords = listOf("add", "new", "model", "create", "Add", "custom model", "xinjian"),
            breadcrumb = "Agents & AI Models > Model profiles > New",
        ),
        SettingsSearchItem(
            id = "agent_model_apikey",
            title = "API Key & custom Base URL endpoint",
            subtitle = "Configure Model API keys, proxy forwarding endpoints and reverse proxy URLs",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.MODEL_PROFILES,
            icon = RuntimeIconName.Key,
            keywords = listOf("apikey", "api key", "base url", "endpoint", "url", "endpoint", "secret key", "proxy endpoint", "miyao", "duandian"),
            breadcrumb = "Agents & AI Models > Model profiles > Keys & endpoints",
        ),
        SettingsSearchItem(
            id = "agent_model_temp",
            title = "Model sampling Temperature & Top P",
            subtitle = "Adjust how divergent the LLM's output is and the deterministic sampling probability",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.MODEL_PROFILES,
            icon = RuntimeIconName.Tune,
            keywords = listOf("temperature", "top_p", "top p", "temperature", "sampling", "randomness", "wendu", "caiyang"),
            breadcrumb = "Agents & AI Models > Model profiles > Inference parameters",
        ),
        SettingsSearchItem(
            id = "agent_model_context_window",
            title = "Context Window & max output",
            subtitle = "Set the Model's maximum context Token limit and per-reply Max Tokens",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.MODEL_PROFILES,
            icon = RuntimeIconName.Tune,
            keywords = listOf("context window", "max tokens", "tokens", "token", "context window", "output length", "peie"),
            breadcrumb = "Agents & AI Models > Model profiles > Token quota",
        ),
        SettingsSearchItem(
            id = "agent_model_vision",
            title = "Visual understanding & image input (Vision)",
            subtitle = "Enable direct image encoding and multimodal vision recognition for the Model",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.MODEL_PROFILES,
            icon = RuntimeIconName.Image,
            keywords = listOf("vision", "image", "multimodal", "Vision", "Image", "multimodal", "tupian", "shijue"),
            breadcrumb = "Agents & AI Models > Model profiles > Multimodal capabilities",
        ),
        SettingsSearchItem(
            id = "agent_model_reasoning",
            title = "Deep thinking tags (Thinking / Reasoning Effort)",
            subtitle = "Supports reasoning mode for DeepSeek R1 and OpenAI o1/o3-mini",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.MODEL_PROFILES,
            icon = RuntimeIconName.Brain,
            keywords = listOf("thinking", "reasoning", "r1", "o1", "o3", "deep thinking", "thinking tags", "reasoning effort", "shendusikao"),
            breadcrumb = "Agents & AI Models > Model profiles > Deep thinking",
        ),
        SettingsSearchItem(
            id = "agent_local_llm",
            title = "Local LLM offline inference (llama.cpp)",
            subtitle = "Import or download GGUF Models for offline inference on ARM64 devices",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.LOCAL_LLM,
            icon = RuntimeIconName.Cpu,
            keywords = listOf("llama", "llm", "gguf", "on-device", "Offline", "local LLM", "bendi", "lixian", "qwen", "deepseek-r1"),
            badge = "on-device",
            breadcrumb = "Agents & AI Models > Local LLM",
        ),
        SettingsSearchItem(
            id = "agent_local_gguf_import",
            title = "Import local quantized GGUF Model files",
            subtitle = "Import offline GGUF Models in formats like Q4_K_M, Q8_0 from phone storage",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.LOCAL_LLM,
            icon = RuntimeIconName.FolderDownload,
            keywords = listOf("gguf", "q4_k_m", "q8_0", "model file", "import model", "daorumoxing"),
            breadcrumb = "Agents & AI Models > Local LLM > GGUF import",
        ),
        SettingsSearchItem(
            id = "agent_local_threads",
            title = "Local inference CPU threads & context capacity",
            subtitle = "Fine-tune llama.cpp's CPU inference thread count and allocated context memory",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.LOCAL_LLM,
            icon = RuntimeIconName.Tune,
            keywords = listOf("threads", "cpu", "context size", "thread count", "offline performance", "xianchenshu"),
            breadcrumb = "Agents & AI Models > Local LLM > Performance settings",
        ),
        SettingsSearchItem(
            id = "agent_quick_phrases",
            title = "Quick phrases & common commands",
            subtitle = "Customize the Hub's empty-page quick start cards and frequently used prompt templates",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.QUICK_PHRASES,
            icon = RuntimeIconName.Chat,
            keywords = listOf("prompt", "phrase", "prompt", "quick phrases", "common instructions", "template", "kuaijie", "tishici"),
            breadcrumb = "Agents & AI Models > Quick phrases",
        ),
        SettingsSearchItem(
            id = "agent_stats",
            title = "Statistics & usage dashboard",
            subtitle = "View Token consumption, activity heatmap, Model and topic rankings",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.STATS,
            icon = RuntimeIconName.NavDashboard,
            keywords = listOf("token", "stats", "usage", "usage", "statistics", "heatmap", "consumption", "cost", "tongji"),
            breadcrumb = "Agents & AI Models > Statistics",
        ),
        SettingsSearchItem(
            id = "agent_tool_center",
            title = "Plugin Center",
            subtitle = "Download, import and update Plugins; view installed content and built-in features",
            category = SettingsSearchCategory.CORE_FEATURE,
            target = SettingsSearchTarget.TOOL_CENTER,
            icon = RuntimeIconName.Wrench,
            keywords = listOf("tools", "plugin", "qemu", "python", "node", "tool center", "plugin management", "plugin", "Install", "import file", "txplugin", "built-in features", "gongju", "chajian"),
            badge = "Ecosystem",
            breadcrumb = "Settings > Plugin Center",
        ),
        SettingsSearchItem(
            id = "agent_thinking_display",
            title = "Thinking stream display & collapse control",
            subtitle = "Control whether the reasoning chain of thinking-stream Models like DeepSeek is expanded by default",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_EXECUTION,
            icon = RuntimeIconName.Brain,
            keywords = listOf("thinking", "expand", "thinking stream", "collapse", "expand", "chain of thought", "sikaoliu"),
            breadcrumb = "Agents & AI Models > Agent execution parameters > Thinking stream",
        ),
        SettingsSearchItem(
            id = "agent_thinking_translate",
            title = "Automatic Chinese-English thinking stream translation",
            subtitle = "Automatically translate foreign-language thinking streams into Simplified Chinese to make them easier to read",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_EXECUTION,
            icon = RuntimeIconName.Globe,
            keywords = listOf("translate", "translation", "translate", "thinking stream translation", "Chinese", "zidongfanyi"),
            badge = "Handy",
            breadcrumb = "Agents & AI Models > Agent execution parameters > Auto translation",
        ),
        SettingsSearchItem(
            id = "agent_system_prompt",
            title = "Custom global System Prompt",
            subtitle = "Set the AI Agent's preset persona, capability preferences and Sandbox code of conduct",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_EXECUTION,
            icon = RuntimeIconName.Prompt,
            keywords = listOf("system prompt", "prompt", "system prompt", "persona", "custom instructions", "xitongtishici"),
            breadcrumb = "Agents & AI Models > Agent execution parameters > System prompt",
        ),
        SettingsSearchItem(
            id = "agent_compaction",
            title = "Automatic context compression & trimming (Compaction)",
            subtitle = "Automatically summarize history context when a long conversation exceeds the preset threshold, to prevent Token overflow",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_EXECUTION,
            icon = RuntimeIconName.Compress,
            keywords = listOf("compaction", "compress", "summary", "context compression", "trimming", "summary", "shangxiawen"),
            breadcrumb = "Agents & AI Models > Agent execution parameters > Context compression",
        ),
        SettingsSearchItem(
            id = "agent_tool_rounds",
            title = "Tool call per-round and max rounds limit",
            subtitle = "Prevent the Agent from looping endlessly by setting per-round and global Tool call round limits",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_EXECUTION,
            icon = RuntimeIconName.Tune,
            keywords = listOf("rounds", "tool limit", "rounds", "call limit", "loop prevention", "lunshu"),
            breadcrumb = "Agents & AI Models > Agent execution parameters > Round limit",
        ),
        SettingsSearchItem(
            id = "agent_failures_circuit",
            title = "Consecutive failure circuit breaker (Max Failures)",
            subtitle = "Automatically trip the breaker and ask the user when consecutive Tool call errors reach the threshold",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_EXECUTION,
            icon = RuntimeIconName.Alert,
            keywords = listOf("failure", "circuit", "circuit breaker", "consecutive failures", "fault tolerance", "rongduan"),
            breadcrumb = "Agents & AI Models > Agent execution parameters > Fault-tolerance breaker",
        ),
        SettingsSearchItem(
            id = "agent_cmd_timeout",
            title = "PRoot foreground command execution timeout",
            subtitle = "Set the default timeout for foreground commands (1~60 minutes) to prevent command deadlocks",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_EXECUTION,
            icon = RuntimeIconName.Alarm,
            keywords = listOf("timeout", "command timeout", "timeout", "command timeout", "chaoshi"),
            breadcrumb = "Agents & AI Models > Agent execution parameters > Command timeout",
        ),
        SettingsSearchItem(
            id = "agent_approval_mode",
            title = "Approval Mode",
            subtitle = "Configure whether high-risk Shell commands and file modifications require user confirmation in a dialog",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_EXECUTION,
            icon = RuntimeIconName.Shield,
            keywords = listOf("approval", "confirm", "approval", "Confirm", "dangerous operation", "shenpi", "steer", "guide", "queue", "send while running"),
            breadcrumb = "Agents & AI Models > Agent execution parameters > Operation approval",
        ),
        hashlineSearchItem,
        SettingsSearchItem(
            id = "agent_subagents",
            title = "Sub-Agent role dispatch",
            subtitle = "Configure auto-delegation strategy and available specialist sub-Agent roles",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_SUBAGENTS,
            icon = RuntimeIconName.Bot,
            keywords = listOf("subagent", "sub-agent", "Delegation", "division of labor", "role", "multi-agent", "zizhinengeti"),
            breadcrumb = "Agents & AI Models > Sub-Agent management",
        ),
        SettingsSearchItem(
            id = "agent_subagent_roles",
            title = "Architect & Debugger role management",
            subtitle = "Manage built-in and custom roles like Architect, Developer, Reviewer",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_SUBAGENTS,
            icon = RuntimeIconName.Admin,
            keywords = listOf("architect", "developer", "reviewer", "debugger", "architect", "debugger expert", "role"),
            breadcrumb = "Agents & AI Models > Sub-Agents > Role definitions",
        ),
        SettingsSearchItem(
            id = "agent_skills",
            title = "Skills library & prompt extensions",
            subtitle = "Manage Skill prompts, automation script packages and Runtime capability extensions",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_SKILLS,
            icon = RuntimeIconName.Sparkles,
            keywords = listOf("skills", "skill", "skill", "script", "skill package", "jineng"),
            breadcrumb = "Agents & AI Models > Skills",
        ),
        SettingsSearchItem(
            id = "agent_skill_import",
            title = "Import & export custom Skill packages",
            subtitle = "Import a local directory or archive containing SKILL.md and scripts",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.AGENT_SKILLS,
            icon = RuntimeIconName.FolderDownload,
            keywords = listOf("skill import", "export", "import skill", "export skill", "daorujineng"),
            breadcrumb = "Agents & AI Models > Skills > Import/Export",
        ),
        SettingsSearchItem(
            id = "agent_mcp",
            title = "MCP protocol ecosystem & services",
            subtitle = "Manage Model Context Protocol services such as SQLite, Git and Fetch",
            category = SettingsSearchCategory.AGENT,
            target = SettingsSearchTarget.MCP_SETTINGS,
            icon = RuntimeIconName.Network,
            keywords = listOf("mcp", "model context protocol", "server", "sqlite", "git", "fetch", "xieyi"),
            breadcrumb = "Agents & AI Models > MCP Protocol ecosystem",
        ),
        *mcpProtocolSearchItems.toTypedArray(),

        // ==================== 2. Linux 容器沙箱与存储 ====================
        SettingsSearchItem(
            id = "linux_distro",
            title = "Linux distro management",
            subtitle = "Multiple coexisting Sandboxes, image pulls (Ubuntu/Debian/Arch/Alpine) and primary system switching",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.DISTRO_MANAGEMENT,
            icon = RuntimeIconName.Server,
            keywords = listOf("distro", "rootfs", "ubuntu", "debian", "arch", "alpine", "kali", "fedora", "Distribution", "image", "sandbox", "faxingban", "jingxiang"),
            badge = "Container",
            breadcrumb = "Linux Containers & Storage > Distro management",
        ),
        SettingsSearchItem(
            id = "linux_distro_ubuntu",
            title = "Ubuntu 22.04 / 24.04 Sandbox system",
            subtitle = "The most common Linux container, with a mature ecosystem that suits all kinds of dev toolchains",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.DISTRO_MANAGEMENT,
            icon = RuntimeIconName.Ubuntu,
            keywords = listOf("ubuntu", "apt", "jammy", "noble", "ubuntu", "wubantu"),
            breadcrumb = "Linux Containers & Storage > Distro management > Ubuntu",
        ),
        SettingsSearchItem(
            id = "linux_distro_debian",
            title = "Debian 12 Bookworm lightweight Sandbox",
            subtitle = "Minimal resource usage; runs a stable Linux environment with very low memory",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.DISTRO_MANAGEMENT,
            icon = RuntimeIconName.Debian,
            keywords = listOf("debian", "bookworm", "apt", "debian", "deb"),
            breadcrumb = "Linux Containers & Storage > Distro management > Debian",
        ),
        SettingsSearchItem(
            id = "linux_distro_arch",
            title = "Arch Linux rolling-release Sandbox",
            subtitle = "Pacman package repository; get the latest compilers and toolchains fast",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.DISTRO_MANAGEMENT,
            icon = RuntimeIconName.Arch,
            keywords = listOf("arch", "pacman", "aur", "rolling release", "archlinux"),
            breadcrumb = "Linux Containers & Storage > Distro management > Arch Linux",
        ),
        SettingsSearchItem(
            id = "linux_distro_alpine",
            title = "Alpine Linux minimal micro-container",
            subtitle = "Lightweight musl libc-based distro; the image is only a few MB and starts extremely fast",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.DISTRO_MANAGEMENT,
            icon = RuntimeIconName.Alpine,
            keywords = listOf("alpine", "apk", "musl", "minimal", "compact"),
            breadcrumb = "Linux Containers & Storage > Distro management > Alpine Linux",
        ),
        SettingsSearchItem(
            id = "linux_storage_usage",
            title = "Storage management & space analysis",
            subtitle = "Analyze storage usage by Linux Sandbox, Plugin tools, project Workspaces and Skills",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.STORAGE_USAGE,
            icon = RuntimeIconName.Storage,
            keywords = listOf("storage", "disk", "clean", "Storage", "disk", "space", "Clean up", "Usage", "cunchu", "kongjian"),
            breadcrumb = "Linux Containers & Storage > Storage management",
        ),
        SettingsSearchItem(
            id = "linux_storage_clean",
            title = "Clear Build cache & temp files (Cache Clean)",
            subtitle = "Safely free Gradle dependency cache, temporary logs and unused install packages",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.STORAGE_USAGE,
            icon = RuntimeIconName.Trash,
            keywords = listOf("clean", "cache", "trash", "Clean up", "cache", "junk", "free space", "qingli"),
            badge = "Clean up",
            breadcrumb = "Linux Containers & Storage > Storage management > Cache cleanup",
        ),
        SettingsSearchItem(
            id = "linux_storage_mounts",
            title = "Storage mounts and sharing",
            subtitle = "PRoot Host storage mapping (-b /sdcard) to access phone local files and the Downloads folder",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.STORAGE_MOUNTS,
            icon = RuntimeIconName.SdCard,
            keywords = listOf("mount", "sdcard", "bind", "mount", "share", "storage mapping", "gallery", "Download", "guazai", "sdka"),
            breadcrumb = "Linux Containers & Storage > Storage mounts",
        ),
        SettingsSearchItem(
            id = "linux_storage_custom_mount",
            title = "Add custom Host directory mount point",
            subtitle = "Precisely mount a specified Android directory into a Linux virtual path",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.STORAGE_MOUNTS,
            icon = RuntimeIconName.Plus,
            keywords = listOf("bind mount", "custom mount", "Add mount", "Custom mounts", "tianjiaguazai"),
            breadcrumb = "Linux Containers & Storage > Storage mounts > New mount point",
        ),
        SettingsSearchItem(
            id = "linux_env_vars",
            title = "Sandbox environment variables",
            subtitle = "Inject global user environment variables (PATH, EXPORT) for the Terminal, Agent and Sandbox tools",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.ENV_VARS,
            icon = RuntimeIconName.Key,
            keywords = listOf("env", "environment", "export", "path", "Environment variables", "variable", "huanjingbianliang"),
            breadcrumb = "Linux Containers & Storage > Environment variables",
        ),
        SettingsSearchItem(
            id = "linux_env_proxy",
            title = "Network proxy environment variables (HTTP_PROXY / HTTPS_PROXY)",
            subtitle = "Configure a LAN proxy for command-line tools like apt, curl, git, pip",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.ENV_VARS,
            icon = RuntimeIconName.Network,
            keywords = listOf("http_proxy", "https_proxy", "proxy", "network proxy", "vpn", "proxy", "daili"),
            breadcrumb = "Linux Containers & Storage > Environment variables > Network proxy",
        ),
        SettingsSearchItem(
            id = "linux_ssh",
            title = "SSH remote access service",
            subtitle = "Built-in OpenSSH server, public key authentication and LAN remote Terminal access",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.SSH_SETTINGS,
            icon = RuntimeIconName.Network,
            keywords = listOf("ssh", "remote", "terminal", "port 22", "remote", "public key", "Port", "yuancheng"),
            breadcrumb = "Linux Containers & Storage > SSH remote access",
        ),
        SettingsSearchItem(
            id = "linux_ssh_port",
            title = "SSH service listening port (default 8022)",
            subtitle = "Customize the SSH Server listening port (1024~65535) to avoid conflicts with the Host or other services",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.SSH_SETTINGS,
            icon = RuntimeIconName.Tune,
            keywords = listOf("ssh port", "port", "Port", "8022", "2222", "duankou"),
            breadcrumb = "Linux Containers & Storage > SSH remote access > Port configuration",
        ),
        SettingsSearchItem(
            id = "linux_ssh_pubkey",
            title = "Import SSH authorized public keys (authorized_keys)",
            subtitle = "Paste your computer's id_rsa.pub public key for fast passwordless SSH login",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.SSH_SETTINGS,
            icon = RuntimeIconName.Key,
            keywords = listOf("authorized_keys", "public key", "public key", "passwordless login", "gongyao"),
            breadcrumb = "Linux Containers & Storage > SSH remote access > Public key authentication",
        ),
        SettingsSearchItem(
            id = "linux_ftp",
            title = "FTP remote file access",
            subtitle = "Mount the Linux root directory (/) for direct transfers with FileZilla or a file explorer on your computer",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.FTP_SETTINGS,
            icon = RuntimeIconName.FolderOpen,
            keywords = listOf("ftp", "filezilla", "sftp", "file transfer", "transfer", "remote files", "wenjianchuanshu"),
            breadcrumb = "Linux Containers & Storage > FTP remote files",
        ),
        SettingsSearchItem(
            id = "linux_ftp_credentials",
            title = "FTP port & user password authentication",
            subtitle = "Customize the FTP listening port and access account/password to keep LAN transfers secure",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.FTP_SETTINGS,
            icon = RuntimeIconName.Key,
            keywords = listOf("ftp port", "password", "Password", "ftp account", "mima"),
            breadcrumb = "Linux Containers & Storage > FTP remote files > Authentication security",
        ),
        SettingsSearchItem(
            id = "linux_web_chat",
            title = "TaiXu Hub Web workspace",
            subtitle = "Access the TaiXu Agent and Workspace directly from a computer browser on the LAN (PIN verification)",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.WEB_CHAT,
            icon = RuntimeIconName.Globe,
            keywords = listOf("web", "browser", "pin", "LAN", "computer collaboration", "web client", "xiezuotai"),
            breadcrumb = "Linux Containers & Storage > Web collaboration console",
        ),
        SettingsSearchItem(
            id = "linux_apps",
            title = "Android app management",
            subtitle = "Sync Host system/user apps; view frozen state and background network restrictions",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.APP_MANAGEMENT,
            icon = RuntimeIconName.Package,
            keywords = listOf("app", "package", "freeze", "Apps", "freeze", "Package name", "yingyong"),
            breadcrumb = "Linux Containers & Storage > App management",
        ),
        SettingsSearchItem(
            id = "linux_privilege_mode",
            title = "System run privilege mode",
            subtitle = "Switch run mode between rootless PRoot Sandbox, Root privilege or Shizuku authorization",
            category = SettingsSearchCategory.LINUX_ENV,
            target = SettingsSearchTarget.PRIVILEGE_MODE,
            icon = RuntimeIconName.Key,
            keywords = listOf("root", "shizuku", "proot", "privilege", "privilege", "mode", "Authorize", "tequan"),
            breadcrumb = "Linux Containers & Storage > Privileged run mode",
        ),

        // ==================== 3. 外观、字号与终端定制 ====================
        SettingsSearchItem(
            id = "appearance_theme",
            title = "Theme light/dark mode",
            subtitle = "Uses Miuix native colors; supports light, dark and follow system",
            category = SettingsSearchCategory.APPEARANCE,
            target = SettingsSearchTarget.THEME_MODE,
            icon = RuntimeIconName.Palette,
            keywords = listOf("theme", "dark", "light", "color", "theme", "Light", "Dark", "Obsidian", "colors", "appearance & experience", "look and feel", "zhuti"),
            breadcrumb = "Appearance & Experience > Theme mode",
        ),
        SettingsSearchItem(
            id = "appearance_font_scale",
            title = "App font size & page scaling",
            subtitle = "Adjust TaiXu's UI-wide text size and layout scale (0.8x ~ 1.3x)",
            category = SettingsSearchCategory.APPEARANCE,
            target = SettingsSearchTarget.FONT_SCALE,
            icon = RuntimeIconName.FontSize,
            keywords = listOf("font", "scale", "size", "font size", "text size", "zoom", "typography", "zihao"),
            breadcrumb = "Appearance & Experience > Font size & typography",
        ),
        SettingsSearchItem(
            id = "appearance_terminal",
            title = "Terminal customization (font/size/colors/haptics)",
            subtitle = "Configure Linux Terminal font size, color schemes like Obsidian Black/Hacker Green, and key vibration",
            category = SettingsSearchCategory.APPEARANCE,
            target = SettingsSearchTarget.TERMINAL_SETTINGS,
            icon = RuntimeIconName.Terminal,
            keywords = listOf("terminal", "color scheme", "font", "vibrate", "terminal font", "terminal colors", "Vibrate", "color scheme", "zhongduan"),
            breadcrumb = "Appearance & Experience > Terminal customization",
        ),
        SettingsSearchItem(
            id = "appearance_terminal_fontsize",
            title = "Fine-tune Terminal font size (10sp~24sp)",
            subtitle = "Adjust the PTY command-line Terminal's character size and line spacing at pixel level",
            category = SettingsSearchCategory.APPEARANCE,
            target = SettingsSearchTarget.TERMINAL_SETTINGS,
            icon = RuntimeIconName.FontSize,
            keywords = listOf("terminal font size", "terminal text size", "character size", "sp", "zhongduanzihao"),
            breadcrumb = "Appearance & Experience > Terminal customization > Font size",
        ),
        SettingsSearchItem(
            id = "appearance_terminal_colorscheme",
            title = "Terminal color schemes (Obsidian Black / Hacker Green / Retro Amber / Deep Sea Aurora)",
            subtitle = "Four built-in Terminal color schemes: Obsidian Black, Hacker Green, Retro Amber and Deep Sea Aurora",
            category = SettingsSearchCategory.APPEARANCE,
            target = SettingsSearchTarget.TERMINAL_SETTINGS,
            icon = RuntimeIconName.Palette,
            keywords = listOf("obsidian", "matrix", "amber", "aurora", "obsidian black", "hacker green", "retro amber", "deep sea aurora", "terminal theme", "command-line colors"),
            breadcrumb = "Appearance & Experience > Terminal customization > Color scheme",
        ),
        SettingsSearchItem(
            id = "appearance_terminal_haptic",
            title = "Terminal soft keyboard haptic vibration feedback",
            subtitle = "Trigger a light linear motor haptic vibration when typing keys in the Terminal",
            category = SettingsSearchCategory.APPEARANCE,
            target = SettingsSearchTarget.TERMINAL_SETTINGS,
            icon = RuntimeIconName.Vibrate,
            keywords = listOf("vibrate", "haptic", "haptics", "Vibrate", "motor feedback", "zhendong"),
            breadcrumb = "Appearance & Experience > Terminal customization > Haptic feedback",
        ),
        SettingsSearchItem(
            id = "appearance_language",
            title = "Interface Language",
            subtitle = "Switch app language (Simplified Chinese / English / Follow system)",
            category = SettingsSearchCategory.APPEARANCE,
            target = SettingsSearchTarget.LANGUAGE_SETTINGS,
            icon = RuntimeIconName.Globe,
            keywords = listOf("language", "locale", "chinese", "english", "language", "Chinese", "english", "yuyan"),
            breadcrumb = "Appearance & Experience > Interface language",
        ),

        // ==================== 4. 系统保活与开发者诊断 ====================
        SettingsSearchItem(
            id = "system_battery",
            title = "Background running & battery optimization whitelist",
            subtitle = "Ignore battery optimization to prevent Android from killing Sandbox processes while sleeping in the background",
            category = SettingsSearchCategory.SYSTEM_DEV,
            target = SettingsSearchTarget.BATTERY_OPTIMIZATION,
            icon = RuntimeIconName.Battery,
            keywords = listOf("battery", "background", "keep alive", "keep alive", "battery", "whitelist", "background", "baohuo", "dianchi"),
            badge = "Important",
            breadcrumb = "System Keep-Alive & Developer > Battery optimization whitelist",
        ),
        SettingsSearchItem(
            id = "system_phantom",
            title = "Phantom Process limit",
            subtitle = "Detect the Android 12+ 32-process limit and provide a one-tap unlock or ADB fix command",
            category = SettingsSearchCategory.SYSTEM_DEV,
            target = SettingsSearchTarget.PHANTOM_PROCESS,
            icon = RuntimeIconName.Bug,
            keywords = listOf("phantom", "process", "limit", "32", "phantom processes", "process limit", "android 12", "youling"),
            badge = "Must-read",
            breadcrumb = "System Keep-Alive & Developer > Phantom process fix",
        ),
        SettingsSearchItem(
            id = "system_oem_autostart",
            title = "OEM deep sleep protection (MIUI/HarmonyOS autostart)",
            subtitle = "Keep-alive setup guides for Xiaomi's app battery saver, Huawei's autostart management and OPPO/vivo",
            category = SettingsSearchCategory.SYSTEM_DEV,
            target = SettingsSearchTarget.PERMISSION_GUIDE,
            icon = RuntimeIconName.Shield,
            keywords = listOf("miui", "hyperos", "harmonyos", "autostart", "app battery saver", "autostart", "prevent sleep"),
            breadcrumb = "System Keep-Alive & Developer > OEM deep protection",
        ),
        SettingsSearchItem(
            id = "system_developer",
            title = "Developer options & debug mode",
            subtitle = "PRoot verbose log toggle, debug panel and internal Runtime status monitoring",
            category = SettingsSearchCategory.SYSTEM_DEV,
            target = SettingsSearchTarget.DEVELOPER_OPTIONS,
            icon = RuntimeIconName.Admin,
            keywords = listOf("developer", "debug", "logs", "developer", "debug", "Logs", "kaifazhe", "tiaoshi"),
            breadcrumb = "System Keep-Alive & Developer > Developer options",
        ),
        SettingsSearchItem(
            id = "system_adb_logcat",
            title = "Wireless ADB & Logcat log capture",
            subtitle = "Capture system and app crash logs in real time over the LAN via the Kadb protocol, no Root needed",
            category = SettingsSearchCategory.SYSTEM_DEV,
            target = SettingsSearchTarget.ADB_LOGCAT,
            icon = RuntimeIconName.Logs,
            keywords = listOf("adb", "logcat", "crash", "wireless", "Logs", "crash", "wireless adb", "rizhi"),
            breadcrumb = "System Keep-Alive & Developer > Wireless ADB logs",
        ),
        SettingsSearchItem(
            id = "system_custom_iteration",
            title = "Custom Iteration (TaiXuDev)",
            subtitle = "Use AI in the phone Sandbox to develop TaiXu itself and trigger a cloud APK build (developer feature)",
            category = SettingsSearchCategory.SYSTEM_DEV,
            target = SettingsSearchTarget.CUSTOM_ITERATION,
            icon = RuntimeIconName.Sparkles,
            keywords = listOf("iteration", "taixudev", "fork", "apk", "iteration", "custom build", "diedai"),
            breadcrumb = "System Keep-Alive & Developer > Custom iteration (TaiXuDev)",
        ),
        SettingsSearchItem(
            id = "system_permission_guide",
            title = "Permission configuration check wizard",
            subtitle = "One-tap check of storage permission, notification permission, battery whitelist and autostart permission",
            category = SettingsSearchCategory.SYSTEM_DEV,
            target = SettingsSearchTarget.PERMISSION_GUIDE,
            icon = RuntimeIconName.Shield,
            keywords = listOf("permission", "guide", "storage", "notification", "permission", "Storage", "notification", "autostart", "quanxian"),
            breadcrumb = "System Keep-Alive & Developer > Permission check wizard",
        ),

        // ==================== 5. 工坊工作区与构建环境 ====================
        SettingsSearchItem(
            id = "workshop_settings",
            title = "Workshop projects & Build configuration",
            subtitle = "Manage Workspace project build commands, lifecycle scripts and automated packaging configuration",
            category = SettingsSearchCategory.WORKSHOP,
            target = SettingsSearchTarget.WORKSHOP_SETTINGS,
            icon = RuntimeIconName.Workspace,
            keywords = listOf("workshop", "build", "script", "workshop", "Build", "script", "project", "gongfang", "goujian"),
            breadcrumb = "Workshop & offline Build > Project build configuration",
        ),
        SettingsSearchItem(
            id = "workshop_env",
            title = "Workshop offline environment (Android SDK/NDK)",
            subtitle = "Configure the offline Android SDK, NDK, Gradle, CMake and JDK toolchain inside the Sandbox",
            category = SettingsSearchCategory.WORKSHOP,
            target = SettingsSearchTarget.WORKSHOP_ENVIRONMENT,
            icon = RuntimeIconName.Android,
            keywords = listOf("sdk", "ndk", "gradle", "cmake", "jdk", "offline build", "android sdk", "huanjing"),
            badge = "Offline SDK",
            breadcrumb = "Workshop & offline Build > Offline dev environment",
        ),
        SettingsSearchItem(
            id = "workshop_ndk_path",
            title = "Android NDK toolchain path configuration",
            subtitle = "Specify the C/C++ cross-compile NDK path; supports CMake and native mobile builds",
            category = SettingsSearchCategory.WORKSHOP,
            target = SettingsSearchTarget.WORKSHOP_ENVIRONMENT,
            icon = RuntimeIconName.Code,
            keywords = listOf("ndk", "ndkpath", "c++", "cmake", "cross-compile", "ndk path"),
            breadcrumb = "Workshop & offline Build > Offline dev environment > NDK",
        ),
        SettingsSearchItem(
            id = "workshop_signing",
            title = "APK Signing Keys & Certificates",
            subtitle = "Configure the Android signing Keystore, alias and signing certificate",
            category = SettingsSearchCategory.WORKSHOP,
            target = SettingsSearchTarget.WORKSHOP_SIGNING,
            icon = RuntimeIconName.Key,
            keywords = listOf("signing", "keystore", "apk", "cert", "Signing", "Certificate", "Keystore", "qianming"),
            breadcrumb = "Workshop & Offline Build > APK Signing",
        ),
        SettingsSearchItem(
            id = "workshop_signing_alias",
            title = "Keystore Key Alias & Password",
            subtitle = "Manage the Key Alias and password for Release and Debug builds",
            category = SettingsSearchCategory.WORKSHOP,
            target = SettingsSearchTarget.WORKSHOP_SIGNING,
            icon = RuntimeIconName.Key,
            keywords = listOf("alias", "keypass", "storepass", "Alias", "Key password", "bieming"),
            breadcrumb = "Workshop & Offline Build > APK Signing > Certificate Alias",
        ),
        SettingsSearchItem(
            id = "workshop_script_init",
            title = "Init Project Initialization Lifecycle Script",
            subtitle = "Configure dependency download and preparation commands run automatically when a project is created or opened",
            category = SettingsSearchCategory.WORKSHOP,
            target = SettingsSearchTarget.WORKSHOP_SETTINGS,
            icon = RuntimeIconName.Edit,
            keywords = listOf("init script", "lifecycle", "Init script", "chushihua"),
            breadcrumb = "Workshop & Offline Build > Build Scripts > Init",
        ),
        SettingsSearchItem(
            id = "workshop_script_build",
            title = "Build Project Compile & Package Script",
            subtitle = "Configure packaging commands such as Gradle assembleRelease and Flutter build",
            category = SettingsSearchCategory.WORKSHOP,
            target = SettingsSearchTarget.WORKSHOP_SETTINGS,
            icon = RuntimeIconName.Play,
            keywords = listOf("build script", "assemble", "Build script", "Package command", "bianyi"),
            breadcrumb = "Workshop & Offline Build > Build Scripts > Build",
        ),
        SettingsSearchItem(
            id = "workshop_workflows",
            title = "Automated Workflows (Workflow)",
            subtitle = "DAG-based automated Task orchestration, step approvals and unattended pipelines",
            category = SettingsSearchCategory.WORKSHOP,
            target = SettingsSearchTarget.WORKFLOWS,
            icon = RuntimeIconName.Hub,
            keywords = listOf("workflow", "dag", "pipeline", "Workflow", "Automation", "Pipeline", "gongzuoliu"),
            breadcrumb = "Workshop & Offline Build > Automated Workflows",
        ),

        // ==================== 6. 太墟核心功能直达 ====================
        SettingsSearchItem(
            id = "nav_home",
            title = "TaiXu Main Scroll (Open Canvas)",
            subtitle = "TaiXu main dashboard, quick Sandbox launch and status overview",
            category = SettingsSearchCategory.CORE_FEATURE,
            target = SettingsSearchTarget.NAV_HOME,
            icon = RuntimeIconName.NavDashboard,
            keywords = listOf("home", "dashboard", "Home", "Canvas", "TaiXu", "zhuye"),
            breadcrumb = "TaiXu Core Shortcuts > Main Scroll",
        ),
        SettingsSearchItem(
            id = "nav_agent_chat",
            title = "ZhiShu AI Pair Programming",
            subtitle = "Main Agent chat interface, pair coding and multi-turn Task collaboration",
            category = SettingsSearchCategory.CORE_FEATURE,
            target = SettingsSearchTarget.NAV_AGENT_CHAT,
            icon = RuntimeIconName.NavMessage,
            keywords = listOf("chat", "agent", "ai", "ZhiShu", "Chat", "Pair", "duihua"),
            breadcrumb = "TaiXu Core Shortcuts > ZhiShu AI Session",
        ),
        SettingsSearchItem(
            id = "nav_workspace",
            title = "Workshop Code Workspace",
            subtitle = "Project file browser, built-in code editor and project manager",
            category = SettingsSearchCategory.CORE_FEATURE,
            target = SettingsSearchTarget.NAV_WORKSPACE,
            icon = RuntimeIconName.NavRepository,
            keywords = listOf("workspace", "files", "project", "Workspace", "File", "Code", "gongzuoqu"),
            breadcrumb = "TaiXu Core Shortcuts > Workshop Workspace",
        ),
        SettingsSearchItem(
            id = "nav_terminal",
            title = "Built-in Interactive Terminal (PTY)",
            subtitle = "Full-featured native Linux PTY Terminal command line, with Sandbox command execution and shortcuts",
            category = SettingsSearchCategory.CORE_FEATURE,
            target = SettingsSearchTarget.NAV_TERMINAL,
            icon = RuntimeIconName.Terminal,
            keywords = listOf("terminal", "pty", "bash", "shell", "Terminal", "Command line", "zhongduan"),
            badge = "Shortcut",
            breadcrumb = "TaiXu Core Shortcuts > Native PTY Terminal",
        ),
        SettingsSearchItem(
            id = "nav_browser",
            title = "Built-in Sandbox Browser",
            subtitle = "Dedicated browser with CDP debugging, network interception Hooks and Agent integration",
            category = SettingsSearchCategory.CORE_FEATURE,
            target = SettingsSearchTarget.NAV_BROWSER,
            icon = RuntimeIconName.Globe,
            keywords = listOf("browser", "cdp", "webview", "Browser", "Web page", "liulanqi"),
            breadcrumb = "TaiXu Core Shortcuts > Built-in Browser",
        ),

        // ==================== 7. 关于与官方社区 ====================
        SettingsSearchItem(
            id = "about_community",
            title = "About TaiXu & Official Community",
            subtitle = "Check for updates, view the open-source license, GitHub repo and official QQ group",
            category = SettingsSearchCategory.ABOUT,
            target = SettingsSearchTarget.ABOUT_COMMUNITY,
            icon = RuntimeIconName.Community,
            keywords = listOf("about", "version", "github", "qq", "community", "About", "Version", "Update", "Open source", "Community group", "guanyu"),
            breadcrumb = "About & Official Community > About TaiXu",
        ),
        SettingsSearchItem(
            id = "about_changelog",
            title = "Changelog & Update Check",
            subtitle = "View release notes, Release changelogs and new feature introductions",
            category = SettingsSearchCategory.ABOUT,
            target = SettingsSearchTarget.ABOUT_COMMUNITY,
            icon = RuntimeIconName.Update,
            keywords = listOf("update", "changelog", "Update", "New version", "Logs", "gengxin"),
            breadcrumb = "About & Official Community > Updates",
        ),
        SettingsSearchItem(
            id = "about_github",
            title = "GitHub Open-Source Repo & Source Code",
            subtitle = "TaiXu open-source project page, submit Issue feedback and contribute code",
            category = SettingsSearchCategory.ABOUT,
            target = SettingsSearchTarget.ABOUT_COMMUNITY,
            icon = RuntimeIconName.Github,
            keywords = listOf("github", "open source", "issue", "Open source", "repository", "kaiyuan"),
            breadcrumb = "About & Official Community > GitHub Repo",
        ),
        SettingsSearchItem(
            id = "about_sponsor",
            title = "Sponsor TaiXu Development",
            subtitle = "Support continued iteration of the TaiXu open-source project and the mobile Linux Sandbox ecosystem",
            category = SettingsSearchCategory.ABOUT,
            target = SettingsSearchTarget.ABOUT_SPONSOR,
            icon = RuntimeIconName.Sponsor,
            keywords = listOf("sponsor", "donate", "Sponsor", "Donate", "Support", "zanzhu"),
            breadcrumb = "About & Official Community > Sponsor the Developer",
        ),
    )
    /**
     * 多维加权匹配算法：
     * - 标题完全匹配：100分
     * - 标题前缀匹配：80分
     * - 标题包含匹配：60分
     * - 关键词包含匹配：40分
     * - 描述包含匹配：25分
     * - 面包屑路径匹配：20分
     * - 分类名称包含匹配：10分
     */
    fun search(query: String): List<SettingsSearchItem> {
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) return allItems

        // 拆分子词（支持空格分割的多词搜索）
        val subQueries = trimmed.split("\\s+".toRegex()).filter { it.isNotEmpty() }

        return allItems
            .mapNotNull { item ->
                var score = 0
                val titleLower = item.title.lowercase()
                val subtitleLower = item.subtitle.lowercase()
                val categoryLower = item.category.label.lowercase()
                val breadcrumbLower = item.breadcrumb?.lowercase().orEmpty()

                // 优先全词匹配
                if (titleLower == trimmed) {
                    score += 100
                } else if (titleLower.startsWith(trimmed)) {
                    score += 80
                } else if (titleLower.contains(trimmed)) {
                    score += 60
                }

                if (item.keywords.any { it.lowercase().contains(trimmed) }) {
                    score += 40
                }

                if (subtitleLower.contains(trimmed)) {
                    score += 25
                }

                if (breadcrumbLower.contains(trimmed)) {
                    score += 20
                }

                if (categoryLower.contains(trimmed)) {
                    score += 10
                }

                // 如果多词搜索，检查各子词的命中情况
                if (subQueries.size > 1) {
                    val allMatched = subQueries.all { sub ->
                        titleLower.contains(sub) ||
                        subtitleLower.contains(sub) ||
                        breadcrumbLower.contains(sub) ||
                        item.keywords.any { it.lowercase().contains(sub) }
                    }
                    if (allMatched) {
                        score += 50
                    }
                }

                if (score > 0) item to score else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }
}

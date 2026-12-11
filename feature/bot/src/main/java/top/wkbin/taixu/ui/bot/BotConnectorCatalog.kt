package top.wkbin.taixu.ui.bot

import android.webkit.CookieManager
import androidx.compose.runtime.Immutable

internal enum class BotConnectorCategory(val title: String) {
    PRODUCTIVITY("Productivity"),
    COMMUNICATION("Communication"),
    DEV_DESIGN("Development & Design"),
    WEB_SESSION("Web account authorization"),
}

@Immutable
internal data class BotConnectorSpec(
    val id: String,
    val name: String,
    val badgeText: String,
    val badgeColorHex: String,
    val category: BotConnectorCategory,
    val summary: String,
    val secretEnvKey: String? = null,
    val tokenLabel: String = "API Token / Access token",
    val defaultMcpUrl: String = "",
    val webLoginUrl: String? = null,
)

internal object BotConnectorCatalog {
    val all: List<BotConnectorSpec> = listOf(
        // 效率
        BotConnectorSpec(
            id = "conn_gdrive",
            name = "Google Drive",
            badgeText = "GD",
            badgeColorHex = "#10B981",
            category = BotConnectorCategory.PRODUCTIVITY,
            summary = "Search cloud docs, sheets and folders; supports web sign-in session or MCP token",
            secretEnvKey = "GOOGLE_DRIVE_TOKEN",
            tokenLabel = "OAuth Access Token / MCP Bearer",
            webLoginUrl = "https://drive.google.com",
        ),
        BotConnectorSpec(
            id = "conn_gcal",
            name = "Google Calendar",
            badgeText = "31",
            badgeColorHex = "#2563EB",
            category = BotConnectorCategory.PRODUCTIVITY,
            summary = "Read schedules, create meeting reminders and query free time slots",
            secretEnvKey = "GOOGLE_CALENDAR_TOKEN",
            webLoginUrl = "https://calendar.google.com",
        ),
        BotConnectorSpec(
            id = "conn_notion",
            name = "Notion",
            badgeText = "N",
            badgeColorHex = "#1E293B",
            category = BotConnectorCategory.PRODUCTIVITY,
            summary = "Read and write knowledge base pages and databases; supports official MCP or web session authorization",
            secretEnvKey = "NOTION_TOKEN",
            tokenLabel = "Notion Integration Token (ntn_...)",
            defaultMcpUrl = "https://mcp.notion.com/mcp",
            webLoginUrl = "https://www.notion.so/login",
        ),
        BotConnectorSpec(
            id = "conn_atlassian",
            name = "Atlassian",
            badgeText = "A",
            badgeColorHex = "#0284C7",
            category = BotConnectorCategory.PRODUCTIVITY,
            summary = "Connect Jira issues and Confluence team knowledge docs",
            secretEnvKey = "ATLASSIAN_API_TOKEN",
            defaultMcpUrl = "https://mcp.atlassian.com/v1/sse",
            webLoginUrl = "https://id.atlassian.com",
        ),
        BotConnectorSpec(
            id = "conn_gsheets",
            name = "Google Sheets",
            badgeText = "S",
            badgeColorHex = "#059669",
            category = BotConnectorCategory.PRODUCTIVITY,
            summary = "Read and update online spreadsheet data, summarize reports",
            secretEnvKey = "GOOGLE_SHEETS_TOKEN",
            webLoginUrl = "https://docs.google.com/spreadsheets",
        ),
        BotConnectorSpec(
            id = "conn_gdocs",
            name = "Google Docs",
            badgeText = "D",
            badgeColorHex = "#3B82F6",
            category = BotConnectorCategory.PRODUCTIVITY,
            summary = "Write, review and organize online collaborative documents",
            secretEnvKey = "GOOGLE_DOCS_TOKEN",
            webLoginUrl = "https://docs.google.com/document",
        ),
        BotConnectorSpec(
            id = "conn_feishu",
            name = "Feishu (Lark)",
            badgeText = "F",
            badgeColorHex = "#0EA5E9",
            category = BotConnectorCategory.PRODUCTIVITY,
            summary = "Connect Feishu Docs, Bitable and group bot notifications",
            secretEnvKey = "FEISHU_APP_TOKEN",
            tokenLabel = "Feishu Tenant / User Access Token",
            webLoginUrl = "https://www.feishu.cn",
        ),
        // 通信
        BotConnectorSpec(
            id = "conn_gmail",
            name = "Gmail",
            badgeText = "M",
            badgeColorHex = "#EA4335",
            category = BotConnectorCategory.COMMUNICATION,
            summary = "Search email threads, draft replies and summarize important emails",
            secretEnvKey = "GMAIL_ACCESS_TOKEN",
            webLoginUrl = "https://mail.google.com",
        ),
        BotConnectorSpec(
            id = "conn_outlook",
            name = "Outlook",
            badgeText = "O",
            badgeColorHex = "#0078D4",
            category = BotConnectorCategory.COMMUNICATION,
            summary = "Manage Microsoft 365 email and calendar collaboration",
            secretEnvKey = "OUTLOOK_ACCESS_TOKEN",
            webLoginUrl = "https://outlook.live.com",
        ),
        BotConnectorSpec(
            id = "conn_slack",
            name = "Slack",
            badgeText = "S",
            badgeColorHex = "#7C3AED",
            category = BotConnectorCategory.COMMUNICATION,
            summary = "Sync channel discussions, search message history and auto-broadcast progress",
            secretEnvKey = "SLACK_BOT_TOKEN",
            tokenLabel = "Slack Bot Token (xoxb-...)",
            webLoginUrl = "https://app.slack.com",
        ),
        BotConnectorSpec(
            id = "conn_x",
            name = "X (Twitter)",
            badgeText = "X",
            badgeColorHex = "#0F172A",
            category = BotConnectorCategory.COMMUNICATION,
            summary = "Track updates and search trending topics via web sign-in session or API",
            secretEnvKey = "X_BEARER_TOKEN",
            webLoginUrl = "https://x.com",
        ),
        BotConnectorSpec(
            id = "conn_teams",
            name = "Microsoft Teams",
            badgeText = "T",
            badgeColorHex = "#4F46E5",
            category = BotConnectorCategory.COMMUNICATION,
            summary = "Connect team channel notifications, meeting notes and collaboration messages",
            secretEnvKey = "TEAMS_ACCESS_TOKEN",
            webLoginUrl = "https://teams.microsoft.com",
        ),
        // 开发与设计
        BotConnectorSpec(
            id = "conn_github",
            name = "GitHub",
            badgeText = "GH",
            badgeColorHex = "#24292F",
            category = BotConnectorCategory.DEV_DESIGN,
            summary = "Manage repository Issues, PR code reviews and Actions status",
            secretEnvKey = "GITHUB_PERSONAL_ACCESS_TOKEN",
            tokenLabel = "GitHub PAT (ghp_... / github_pat_...)",
            defaultMcpUrl = "https://api.githubcopilot.com/mcp/",
            webLoginUrl = "https://github.com/login",
        ),
        BotConnectorSpec(
            id = "conn_linear",
            name = "Linear",
            badgeText = "LN",
            badgeColorHex = "#5E6AD2",
            category = BotConnectorCategory.DEV_DESIGN,
            summary = "Sync dev iteration Issues, roadmaps and bug tracking",
            secretEnvKey = "LINEAR_API_KEY",
            defaultMcpUrl = "https://mcp.linear.app/sse",
            webLoginUrl = "https://linear.app",
        ),
        BotConnectorSpec(
            id = "conn_figma",
            name = "Figma",
            badgeText = "Fg",
            badgeColorHex = "#EC4899",
            category = BotConnectorCategory.DEV_DESIGN,
            summary = "Read design node specs, component Tokens and visual annotations",
            secretEnvKey = "FIGMA_ACCESS_TOKEN",
            webLoginUrl = "https://www.figma.com",
        ),
        // 国内常用网页登录态
        BotConnectorSpec(
            id = "web_xiaohongshu",
            name = "Xiaohongshu (RED) Web",
            badgeText = "X",
            badgeColorHex = "#EF4444",
            category = BotConnectorCategory.WEB_SESSION,
            summary = "After scanning/signing in in the built-in browser, the Bot can use the sign-in session to search notes and comments",
            webLoginUrl = "https://www.xiaohongshu.com",
        ),
        BotConnectorSpec(
            id = "web_zhihu",
            name = "Zhihu",
            badgeText = "Z",
            badgeColorHex = "#0284C7",
            category = BotConnectorCategory.WEB_SESSION,
            summary = "After signing in, supports reading in-depth Q&A, column articles and trending discussions",
            webLoginUrl = "https://www.zhihu.com",
        ),
        BotConnectorSpec(
            id = "web_bilibili",
            name = "Bilibili",
            badgeText = "B",
            badgeColorHex = "#FB7299",
            category = BotConnectorCategory.WEB_SESSION,
            summary = "Keep the web sign-in session to view columns, subtitles and uploader updates",
            webLoginUrl = "https://www.bilibili.com",
        ),
    )

    fun hasWebCookie(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching {
            val raw = CookieManager.getInstance().getCookie(url).orEmpty().trim()
            raw.length > 12 && raw.contains('=')
        }.getOrDefault(false)
    }

    /** 仅过期并清除指定站点 URL 下的 Cookie，不影响其他已登录站点。 */
    fun clearSiteCookies(url: String?) {
        if (url.isNullOrBlank()) return
        runCatching {
            val cm = CookieManager.getInstance()
            val raw = cm.getCookie(url).orEmpty()
            raw.split(';').forEach { pair ->
                val name = pair.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    cm.setCookie(url, "$name=; Max-Age=0; Path=/")
                }
            }
            cm.flush()
        }
    }
}

package top.wkbin.taixu.harness

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * download / search_web 对模型暴露的工具契约。
 *
 * 单独成文件的原因与 [A2uiSurfaceContract] 相同：ProviderClient.TOOLS 在尺寸棘轮内只许缩减，
 * 定义收敛为常量后列表只留一行引用。
 */
internal object RemoteContentTools {
    val DOWNLOAD: ApiToolDefinition = ApiToolDefinition(
        function = ApiFunctionDefinition(
            name = "download",
            description = "Uses the built-in HTTPS downloader to save a remote file into the Workspace. Supports HTTP Range resumable downloads, automatic retries, a max file size limit and optional SHA-256 verification; currently single-connection resume, not multi-threaded chunking. destination must be inside the current Workspace; do not use an absolute Host path.",
            parameters = Json.parseToJsonElement(
                """{"type":"object","properties":{"url":{"type":"string","description":"HTTPS download URL"},"destination":{"type":"string","description":"Target path inside the Workspace, e.g. dist/tool.tar.gz"},"sha256":{"type":"string","description":"Optional SHA-256 hex digest"},"max_attempts":{"type":"integer","description":"Optional max attempts, 1-10, default 3"},"max_bytes":{"type":"integer","description":"Optional max file size (bytes), default 1 GiB, max 4 GiB"}},"required":["url","destination"]}""",
            ).jsonObject,
        ),
    )

    val SEARCH_WEB: ApiToolDefinition = ApiToolDefinition(
        function = ApiFunctionDefinition(
            name = "search_web",
            description = "Web search: sends the query to an external search engine and returns a numbered result list (title/link/snippet). Use it to get time-sensitive info beyond training knowledge, official docs and fact-checking; read-only Tool, does not modify the Workspace. Write the query in the language matching the topic; cite results with [n](url); when snippets are not enough to answer, use download to fetch the full linked page and read it.",
            parameters = Json.parseToJsonElement(
                """{"type":"object","properties":{"query":{"type":"string","description":"Search keywords; the more specific the better, may include a time constraint"},"count":{"type":"integer","minimum":1,"maximum":20,"description":"Number of results to return, default 8"}},"required":["query"]}""",
            ).jsonObject,
        ),
    )
}

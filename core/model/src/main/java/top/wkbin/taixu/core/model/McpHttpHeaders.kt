package top.wkbin.taixu.core.model

/** 校验时不把可能包含凭据的输入拼入异常信息。 */
fun validateMcpHttpHeaders(headers: Map<String, String>) {
    require(headers.keys.map { it.lowercase() }.distinct().size == headers.size) { "Header names must not repeat (case-insensitive)" }
    headers.forEach { (name, value) ->
        require(name.isNotEmpty() && name.all { it in HTTP_TOKEN }) { "Invalid header name format" }
        require(name.lowercase() !in RESERVED_HEADERS) { "Cannot override HTTP/MCP protocol headers" }
        require(value.all { it == '\t' || it.code in 32..126 }) { "Header values only support printable ASCII characters and cannot contain line breaks" }
    }
}

private const val HTTP_TOKEN = "!#$%&'*+-.^_`|~0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
private val RESERVED_HEADERS = setOf(
    "host", "content-length", "content-type", "accept", "connection", "transfer-encoding",
    "mcp-session-id", "mcp-protocol-version", "proxy-authorization", "upgrade", "te", "trailer",
)

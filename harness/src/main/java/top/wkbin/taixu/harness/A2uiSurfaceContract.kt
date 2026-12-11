package top.wkbin.taixu.harness

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * render_surface 工具对 LLM 暴露的契约（名称 / 描述 / 参数 Schema / ApiToolDefinition）。
 *
 * 单独成文件的原因：ProviderClient 的 TOOLS 列表在尺寸棘轮基线内（只许缩减），
 * 这里把定义收敛为一个常量，ProviderClient 只需追加一行引用。
 */
object A2uiSurfaceContract {

    const val TOOL_NAME = "render_surface"

    /**
     * 太墟目录 id。createSurface 必须使用它。目录包含官方 Basic Catalog，并增加 Table。
     * [LEGACY_CATALOG_ID] 是官方 basic catalog；渲染器会把它改写成 [CATALOG_ID]，旧载荷仍能显示。
     */
    const val CATALOG_ID = "https://taixu.app/a2ui/catalog/v1"

    const val LEGACY_CATALOG_ID = "https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json"

    private const val TOOL_DESCRIPTION =
        "Render structured data as a native interactive surface on the device. When the content suits visualization (comparison/ranking/" +
            "forms/dashboards), submit it with this Tool, then summarize in one or two sentences without repeating the data in the body." +
            "messages is a JSON string of an A2UI message array: first createSurface (use a brand-new surfaceId for a new surface), " +
            "then updateComponents (flat components, containers reference child component ids via children/child, exactly one root), " +
            "deleteSurface removes a surface. version is fixed at v0.9; catalogId is fixed to the TaiXu catalog; do not double-escape messages; " +
            "write text as plain constants rather than expressions, and do not invent component types." +
            "Use Table for comparisons and rankings: columns is an array of header strings (max 6 columns), rows are {cells: string array} (max 12 rows), cells the same length as columns." +
            "For everything else use the Basic Catalog: Text/Row/Column/List/Card/Tabs/Modal/Divider/Button/" +
            "TextField/CheckBox/ChoicePicker/Slider/DateTimeInput/Image/Video/AudioPlayer." +
            "User interactions such as clicks on the surface are sent back as [A2UI surface event] messages; handle them or update the surface with the same surfaceId."

    private const val TOOL_SCHEMA_JSON =
        """{"type":"object","properties":{"surfaceId":{"type":"string","description":"Unique surface id (alphanumerics and _ . : -, ≤64 chars); must reuse the original id when updating an existing surface"},"title":{"type":"string","description":"Short surface title (≤80 chars)"},"messages":{"type":"string","description":"JSON string of an A2UI protocol message array; do not double-escape, version is fixed at v0.9, catalogId is fixed to $CATALOG_ID. Example: [{\"version\":\"v0.9\",\"createSurface\":{\"surfaceId\":\"s1\",\"catalogId\":\"$CATALOG_ID\"}},{\"version\":\"v0.9\",\"updateComponents\":{\"surfaceId\":\"s1\",\"components\":[{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"t\"]},{\"id\":\"t\",\"component\":\"Text\",\"text\":\"Hello\"}]}}]"}},"required":["surfaceId","messages"]}"""

    /** ProviderClient.TOOLS 直接引用，避免在棘轮基线文件里展开多行定义。 */
    val TOOL_DEFINITION: ApiToolDefinition = ApiToolDefinition(
        function = ApiFunctionDefinition(
            name = TOOL_NAME,
            description = TOOL_DESCRIPTION,
            parameters = Json.parseToJsonElement(TOOL_SCHEMA_JSON) as JsonObject,
        ),
    )
}

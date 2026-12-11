package top.wkbin.taixu.core.model

import kotlinx.serialization.Serializable

@Serializable
data class AgentSubagent(
    /** Stable identifier used by local dispatch and the optional exact role override. */
    val id: String,
    val name: String,
    val description: String,
    val systemPrompt: String,
    /** Saved model profile used by default; null means inherit the parent session model. */
    val defaultModelId: String? = null,
    /** Concrete model within the saved profile; null uses that profile's first configured model. */
    val defaultModelVariant: String? = null,
    val departmentId: String = AgentDepartments.CUSTOM_ID,
    val isEnabled: Boolean = true,
    val isBuiltin: Boolean = true,
    val sortOrder: Int = 0,
)

@Serializable
data class AgentSubagentIndexEntry(
    val id: String,
    val name: String,
    val description: String,
    val departmentId: String,
)

/** 内置角色目录的界面本地化文案（不落入数据库，避免同步覆盖用户数据）。 */
@Serializable
data class AgentSubagentLocalization(
    val name: String,
    val description: String,
)

@Serializable
data class AgentDepartmentCount(
    val departmentId: String,
    val enabledCount: Int,
)

data class AgentDepartment(
    val id: String,
    val name: String,
    val localizedName: String,
    val icon: String,
    val colorArgb: Long,
    val sortOrder: Int,
)

/** Department metadata mirrored from the vendored Agency Agents divisions catalog. */
object AgentDepartments {
    const val CUSTOM_ID = "custom"

    val agency: List<AgentDepartment> = listOf(
        AgentDepartment("engineering", "Engineering", "Engineering", "Code", 0xFF3B82F6, 0),
        AgentDepartment("design", "Design", "UI/UX Design", "PenTool", 0xFFEC4899, 1),
        AgentDepartment("product", "Product", "Product", "Box", 0xFFD946EF, 2),
        AgentDepartment("project-management", "Project Management", "Project Management", "ClipboardList", 0xFF0EA5E9, 3),
        AgentDepartment("testing", "Testing", "Testing & Quality", "FlaskConical", 0xFFF59E0B, 4),
        AgentDepartment("security", "Security", "Software Security", "ShieldCheck", 0xFFEF4444, 5),
        AgentDepartment("game-development", "Game Development", "Game Development", "Gamepad2", 0xFFA855F7, 6),
        AgentDepartment("spatial-computing", "Spatial Computing", "Spatial Computing", "Boxes", 0xFF06B6D4, 7),
        AgentDepartment("specialized", "Specialized", "R&D Specialties", "Sparkles", 0xFF6366F1, 8),
        AgentDepartment("sanshengliubu", "Three Departments & Six Ministries", "Three Departments & Six Ministries", "Landmark", 0xFFD97706, 9),
    )

    val custom = AgentDepartment(CUSTOM_ID, "Custom", "Custom", "Bot", 0xFF64748B, Int.MAX_VALUE)
    private val byId = (agency + custom).associateBy { it.id }

    fun find(id: String): AgentDepartment = byId[id] ?: custom
}

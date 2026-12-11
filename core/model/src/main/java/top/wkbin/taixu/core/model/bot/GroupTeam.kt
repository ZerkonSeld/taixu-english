package top.wkbin.taixu.core.model.bot

/** Reporting lines projected from a team definition. Missing overrides report to the administrator. */
data class GroupTeam(
    val adminBotId: String,
    val memberIds: Set<String>,
    val supervisors: Map<String, String> = emptyMap(),
) {
    fun supervisorOf(botId: String): String? = when {
        botId == adminBotId || botId !in memberIds -> null
        else -> supervisors[botId]?.takeIf { it in memberIds } ?: adminBotId
    }

    fun directReports(botId: String): Set<String> = memberIds.filterTo(linkedSetOf()) { supervisorOf(it) == botId }

    fun canAssign(callerId: String, targetId: String): Boolean =
        callerId in memberIds && targetId in memberIds && supervisorOf(targetId) == callerId

    fun canInspect(callerId: String, targetId: String): Boolean {
        if (callerId !in memberIds || targetId !in memberIds) return false
        var current: String? = targetId
        val visited = mutableSetOf<String>()
        while (current != null && visited.add(current)) {
            if (current == callerId) return true
            current = supervisorOf(current)
        }
        return false
    }

    fun validate() {
        require(adminBotId in memberIds) { "The lead must be in the team" }
        require(supervisors.keys.all { it in memberIds && it != adminBotId }) { "A supervisor can only be set for regular team members" }
        require(supervisors.values.all { it in memberIds }) { "The direct supervisor must be a member of this team" }
        memberIds.forEach { id ->
            var current: String? = id
            val visited = mutableSetOf<String>()
            while (current != null) {
                require(visited.add(current)) { "Reporting relationships cannot form a cycle" }
                require(visited.size <= MAX_LEVELS) { "Teams support at most three levels; keep simple Tasks on direct reporting" }
                current = supervisorOf(current)
            }
        }
    }

    companion object { const val MAX_LEVELS = 3 }
}

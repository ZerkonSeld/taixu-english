package top.wkbin.taixu.harness.bot.schedule

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** 标准 5 位 Cron：分 时 日 月 周；周字段 0/7 = 周日。 */
data class CronSchedule(
    val minutes: Set<Int>,
    val hours: Set<Int>,
    val daysOfMonth: Set<Int>,
    val months: Set<Int>,
    val daysOfWeek: Set<Int>,
    private val dayOfMonthAny: Boolean,
    private val dayOfWeekAny: Boolean,
) {
    fun matches(time: LocalDateTime): Boolean {
        if (time.minute !in minutes || time.hour !in hours || time.monthValue !in months) return false
        val dom = time.dayOfMonth in daysOfMonth
        val dow = (time.dayOfWeek.value % 7) in daysOfWeek
        return when {
            dayOfMonthAny && dayOfWeekAny -> true
            dayOfMonthAny -> dow
            dayOfWeekAny -> dom
            else -> dom || dow
        }
    }

    /** 严格晚于 [now] 的下一个触发时刻（毫秒）。两年内无匹配返回 null。 */
    fun nextAfter(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        var time = Instant.ofEpochMilli(now).atZone(zone).withSecond(0).withNano(0).plusMinutes(1)
        val limit = time.plusYears(MAX_YEARS)
        while (time.isBefore(limit)) {
            val date = time.toLocalDate()
            time = when {
                time.monthValue !in months -> date.plusMonths(1).withDayOfMonth(1).atStartOfDay(zone)
                !dayMatches(time.toLocalDateTime()) -> date.plusDays(1).atStartOfDay(zone)
                time.hour in hours && time.minute in minutes -> return time.toInstant().toEpochMilli()
                else -> time.plusMinutes(1)
            }
        }
        return null
    }

    private fun dayMatches(time: LocalDateTime): Boolean {
        val dom = time.dayOfMonth in daysOfMonth
        val dow = (time.dayOfWeek.value % 7) in daysOfWeek
        return when {
            dayOfMonthAny && dayOfWeekAny -> true
            dayOfMonthAny -> dow
            dayOfWeekAny -> dom
            else -> dom || dow
        }
    }

    companion object {
        private const val MAX_YEARS = 2L

        fun validate(expression: String): String? = runCatching { parse(expression) }.exceptionOrNull()?.message

        fun parse(expression: String): CronSchedule {
            val parts = expression.trim().split(Regex("\\s+"))
            require(parts.size == 5) { "Cron must have 5 fields: minute hour day month weekday" }
            val minute = parseField(parts[0], 0, 59, "Minute")
            val hour = parseField(parts[1], 0, 23, "Hour")
            val dom = parseField(parts[2], 1, 31, "Sun")
            val month = parseField(parts[3], 1, 12, "Month")
            val dow = parseField(parts[4], 0, 7, "Weekday").let { field ->
                field.copy(values = field.values.map { if (it == 7) 0 else it }.toSet())
            }
            return CronSchedule(
                minutes = minute.values,
                hours = hour.values,
                daysOfMonth = dom.values,
                months = month.values,
                daysOfWeek = dow.values,
                dayOfMonthAny = parts[2] == "*" || parts[2] == "?",
                dayOfWeekAny = parts[4] == "*" || parts[4] == "?",
            )
        }

        private fun parseField(raw: String, min: Int, max: Int, label: String): Field {
            val text = raw.trim()
            require(text.isNotEmpty()) { "$label field is empty" }
            if (text == "*" || text == "?") return Field((min..max).toSet())
            val values = sortedSetOf<Int>()
            text.split(',').forEach { token ->
                require(token.isNotBlank()) { "$label field contains an empty item" }
                val rangePart = token.substringBefore('/')
                val step = if ('/' in token) requireNotNull(token.substringAfter('/').toIntOrNull()) { "$label invalid step: $token" } else 1
                require(step > 0) { "$label step must be greater than 0" }
                val range = when {
                    rangePart == "*" || rangePart == "?" -> min..max
                    '-' in rangePart -> {
                        val start = rangePart.substringBefore('-').toIntOrNull()
                            ?: throw IllegalArgumentException("$label invalid range: $token")
                        val end = rangePart.substringAfter('-').toIntOrNull()
                            ?: throw IllegalArgumentException("$label invalid range: $token")
                        require(start <= end) { "$label range start is greater than end: $token" }
                        start..end
                    }
                    else -> {
                        val value = rangePart.toIntOrNull()
                            ?: throw IllegalArgumentException("$label invalid value: $token")
                        value..(if ('/' in token) max else value)
                    }
                }
                require(range.first >= min && range.last <= max) { "$label out of $min-$max: $token" }
                range.step(step).forEach { values += it }
            }
            require(values.isNotEmpty()) { "$label field has no valid values" }
            return Field(values)
        }

        private data class Field(val values: Set<Int>)
    }
}

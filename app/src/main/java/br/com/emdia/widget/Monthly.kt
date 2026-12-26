package br.com.emdia.widget

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

// Google Tasks exposes individual occurrences, but not the recurrence rule.
// An explicit local rule is used only for a preview in the upcoming list.
data class Monthly(
    val title: String,
    val day: Int,
    val id: String = UUID.randomUUID().toString(),
    val icon: String? = null,
    val lastCompleted: LocalDate? = null,
    val checked: LocalDate? = null
) {
    init {
        require(day in 1..31 && title.isNotBlank())
    }

    fun matches(name: String, date: LocalDate) =
        date.dayOfMonth == day && title.equals(name.trim(), ignoreCase = true)

    fun next(today: LocalDate): LocalDate {
        val after = maxOf(today, lastCompleted ?: today)
        var month = YearMonth.from(after)
        if (day <= after.dayOfMonth) month = month.plusMonths(1)
        // A rule for the 31st skips months which don't have that day.
        while (!month.isValidDay(day)) month = month.plusMonths(1)
        return month.atDay(day)
    }

    fun prediction(today: LocalDate, real: List<Todo>): Todo? {
        val next = next(today)
        val actual = real.filter { matches(it.title, it.date) && it.list != Store.DEMO_LIST }
        if (actual.any { it.date == next }) return null
        return Todo(PREVIEW, id, title, next, icon ?: actual.maxByOrNull { it.date }?.icon)
    }

    companion object {
        const val PREVIEW = "local:monthly"
        fun encode(items: List<Monthly>): String = JSONArray().apply {
            items.forEach { rule ->
                put(JSONObject().put("id", rule.id).put("title", rule.title).put("day", rule.day)
                    .put("icon", rule.icon).put("last", rule.lastCompleted?.toString())
                    .put("checked", rule.checked?.toString()))
            }
        }.toString()

        fun decode(text: String): List<Monthly> {
            val items = JSONArray(text)
            return List(items.length()) {
                val obj = items.getJSONObject(it)
                Monthly(obj.getString("title"), obj.getInt("day"), obj.getString("id"),
                    obj.opt("icon") as? String, (obj.opt("last") as? String)?.let(LocalDate::parse),
                    (obj.opt("checked") as? String)?.let(LocalDate::parse))
            }
        }
    }
}

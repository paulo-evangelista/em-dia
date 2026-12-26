package br.com.emdia.widget

import android.content.Context
import java.time.LocalDate
import java.util.UUID

class Store(context: Context) {
    val prefs = context.getSharedPreferences("today", Context.MODE_PRIVATE)
    val account get() = prefs.getString("account", null)
    val session get() = prefs.getString("session", null)
    val darkCards get() = prefs.getBoolean("darkCards", false)
    val lastSync get() = prefs.getLong("synced", 0)
    val error get() = prefs.getString("error", null)
    val pending get() = decode(prefs.getString("pending", "[]")!!)
    private val cached get() = decode(prefs.getString("cached", "[]")!!)
    val edits get() = decode(prefs.getString("emojiEdits", "[]")!!)
    val demo get() = decode(prefs.getString("demo", "[]")!!).firstOrNull()

    val monthly get() = Monthly.decode(prefs.getString("monthly", "[]")!!)

    fun saveRule(rule: Monthly): Boolean = synchronized(lock) {
        if (monthly.any { it.id != rule.id && it.day == rule.day && it.title.equals(rule.title, true) }) return false
        val rules = monthly.filterNot { it.id == rule.id } + rule
        prefs.edit().putString("monthly", Monthly.encode(rules)).apply()
        true
    }

    fun removeRule(id: String) = synchronized(lock) {
        prefs.edit().putString("monthly", Monthly.encode(monthly.filterNot { it.id == id })).apply()
    }

    fun recordHistory(owner: String, rules: List<Monthly>, found: Map<String, LocalDate>, day: LocalDate) =
        synchronized(lock) {
            if (owner == session) {
                val updated = monthly.map { rule ->
                    if (rule !in rules) rule else rule.copy(checked = day,
                        lastCompleted = listOfNotNull(rule.lastCompleted, found[rule.id]).maxOrNull())
                }
                prefs.edit().putString("monthly", Monthly.encode(updated)).commit()
            }
        }

    fun createDemo() = synchronized(lock) {
        if (demo == null) {
            val task = Todo(DEMO_LIST, UUID.randomUUID().toString(),
                "Regar as plantas (teste)", LocalDate.now())
            prefs.edit().putString("demo", listOf(task).encode()).apply()
        }
    }

    fun removeDemo(key: String): Boolean = synchronized(lock) {
        if (demo?.key != key) return false
        prefs.edit().remove("demo").apply()
        true
    }

    fun allOpen(): List<Todo> = synchronized(lock) {
        val hidden = pending.map { it.key }.toSet()
        val choices = edits.associateBy { it.key }
        listOfNotNull(demo) + cached.filterNot { it.key in hidden }.map { task ->
            choices[task.key]?.let { task.copy(icon = it.icon) } ?: task
        }.sortedBy { it.date }
    }

    fun agenda(day: LocalDate): List<Todo> = synchronized(lock) {
        val real = allOpen()
        val (active, upcoming) = real.partition { it.date <= day }
        val projected = monthly.mapNotNull { it.prediction(day, real) }
        active + (upcoming + projected).sortedBy { it.date }
    }

    fun visible(): List<Todo> = allOpen().filter { it.date <= LocalDate.now() }

    fun chooseEmoji(owner: String?, key: String, emoji: String): Boolean = synchronized(lock) {
        if (Emojis.read(Emojis.marker(emoji)) != emoji) return false
        val preview = monthly.find { key == "${Monthly.PREVIEW}/${it.id}" }
        if (preview != null) return saveRule(preview.copy(icon = emoji))
        val task = allOpen().find { it.key == key } ?: return false
        val changed = task.copy(icon = emoji)
        if (task.list == DEMO_LIST) {
            prefs.edit().putString("demo", listOf(changed).encode()).apply()
        } else {
            if (owner == null || owner != session) return false
            val queue = edits.filterNot { it.key == key } + changed
            prefs.edit().putString("emojiEdits", queue.encode()).apply()
        }
        true
    }

    fun connect(email: String) = synchronized(lock) {
        require(account == null || account == email)
        prefs.edit().putString("account", email)
            .putString("session", session ?: UUID.randomUUID().toString())
            .remove("error").commit()
    }

    fun disconnect() = synchronized(lock) {
        prefs.edit().clear().putBoolean("darkCards", darkCards).commit()
    }

    fun markDone(owner: String, key: String): Boolean = synchronized(lock) {
        if (owner != session) return false
        val task = visible().find { it.key == key && it.list != DEMO_LIST } ?: return false
        prefs.edit().putString("pending", (pending + task).encode()).commit()
    }

    fun finish(owner: String, todo: Todo, accepted: Boolean) = synchronized(lock) {
        if (owner == session) {
            val rules = if (accepted) monthly.map { rule ->
                if (rule.matches(todo.title, todo.date)) rule.copy(lastCompleted = maxOf(
                    todo.date, rule.lastCompleted ?: todo.date)) else rule
            } else monthly
            prefs.edit()
                .putString("monthly", Monthly.encode(rules))
                .putString("pending", pending.filterNot { it.key == todo.key }.encode())
                .apply { if (accepted) putString("cached", cached.filterNot { it.key == todo.key }.encode()) }
                .commit()
        }
    }

    fun replace(owner: String, rows: List<Todo>) = synchronized(lock) {
        if (owner == session) {
            val received = rows.associateBy { it.key }
            val unsent = edits.filter { edit ->
                val remote = received[edit.key]
                remote != null && remote.icon != edit.icon
            }
            prefs.edit().putString("cached", rows.encode())
                .putString("emojiEdits", unsent.encode())
                .putLong("synced", System.currentTimeMillis()).remove("error").commit()
        }
    }

    fun fail(owner: String, message: String) = synchronized(lock) {
        if (owner == session) prefs.edit().putString("error", message).commit()
    }

    companion object {
        const val DEMO_LIST = "local:demo"
        private val lock = Any()
    }
}

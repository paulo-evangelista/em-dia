package br.com.emdia.widget

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeParseException

data class Todo(val list: String, val id: String, val title: String, val date: LocalDate,
                val icon: String? = null) {
    val emoji get() = icon ?: Emojis.FALLBACK
    val key get() = "$list/$id"
}

fun List<Todo>.visibleOn(day: LocalDate) = filter { it.date <= day }.sortedBy { it.date }

fun List<Todo>.encode(): String = JSONArray().apply {
    for (todo in this@encode) put(JSONArray(listOf(todo.list, todo.id, todo.title, todo.date.toString(), todo.icon.orEmpty())))
}.toString()

fun decode(json: String): List<Todo> {
    val rows = JSONArray(json)
    return List(rows.length()) { i ->
        val row = rows.getJSONArray(i)
        Todo(row.getString(0), row.getString(1), row.getString(2), LocalDate.parse(row.getString(3)),
            row.optString(4).ifBlank { null })
    }
}

class HttpError(val code: Int, val reason: String) : IOException("HTTP $code")

fun interface Transport {
    fun request(path: String, patch: JSONObject?, ifMatch: String?): JSONObject
}

class GoogleHttp(private val token: String) : Transport {
    override fun request(path: String, patch: JSONObject?, ifMatch: String?): JSONObject {
        val conn = URI("https://tasks.googleapis.com/tasks/v1/$path").toURL()
            .openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 12000
            conn.readTimeout = 20000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (patch != null) {
                conn.requestMethod = "PATCH"
                if (ifMatch != null) conn.setRequestProperty("If-Match", ifMatch)
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.doOutput = true
                conn.outputStream.use { it.write(patch.toString().toByteArray()) }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val reason = runCatching {
                    val text = conn.errorStream.bufferedReader().use { it.readText() }
                    JSONObject(text).getJSONObject("error").getJSONArray("errors")
                        .getJSONObject(0).getString("reason")
                }.getOrDefault("")
                throw HttpError(code, reason)
            }
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() }.ifBlank { "{}" })
        } finally {
            conn.disconnect()
        }
    }
}

class TasksApi(private val http: Transport) {
    private fun escape(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun pages(query: String, accept: (JSONObject) -> Unit) {
        var token = ""
        do {
            val path = query + if (token.isEmpty()) "" else "&pageToken=" + escape(token)
            val page = http.request(path, null, null)
            val items = page.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) accept(items.getJSONObject(i))
            token = page.optString("nextPageToken")
        } while (token.isNotEmpty())
    }

    // Keep future dates locally so the next day works even without network access.
    fun load(choices: Map<String, String> = emptyMap(),
             canTag: (Todo) -> Boolean = { false }): List<Todo> {
        return buildList {
            pages("users/@me/lists?maxResults=100&fields=nextPageToken,items(id)") { group ->
                val list = group.getString("id")
                val path = "lists/${escape(list)}/tasks?maxResults=100&showCompleted=false" +
                    "&showDeleted=false&showHidden=false&showAssigned=true" +
                    "&fields=nextPageToken,items(id,title,due,status,hidden,deleted,notes,etag,assignmentInfo)"
                pages(path) task@{ task ->
                    if (task.optString("status") != "needsAction" ||
                        task.optBoolean("hidden") || task.optBoolean("deleted")) return@task
                    // Google Tasks uses an RFC 3339 timestamp to encode a calendar day.
                    val date = try {
                        LocalDate.parse(task.optString("due").take(10))
                    } catch (_: DateTimeParseException) {
                        return@task
                    }
                    val notes = task.opt("notes") as? String ?: ""
                    val todo = Todo(list, task.getString("id"),
                        task.optString("title").trim().ifBlank { "Sem título" }, date, Emojis.read(notes))
                    val version = task.opt("etag") as? String ?: ""
                    val choice = choices[todo.key]
                    val tagged = if (choice != null && choice != todo.icon && version.isNotBlank() &&
                        !task.has("assignmentInfo") && canTag(todo)) {
                        Emojis.withChoice(notes, choice)?.let { updated ->
                            saveIcon(todo, updated, version)
                        }
                    } else null
                    add(if (tagged == null) todo else todo.copy(icon = tagged))
                }
            }
        }.distinctBy { it.key }
    }

    // Only write the notes observed at this version. On a conflict leave the other
    // device's version intact and pick it up on the next refresh.
    private fun saveIcon(todo: Todo, updated: String, version: String): String? {
        val path = "lists/${escape(todo.list)}/tasks/${escape(todo.id)}?fields=notes"
        return try {
            val response = http.request(path, JSONObject().put("notes", updated), version)
            Emojis.read(response.optString("notes"))
        } catch (e: HttpError) {
            if (e.code == 401) throw e
            null
        } catch (_: IOException) {
            null
        }
    }

    fun recentMonthly(rules: List<Monthly>, day: LocalDate): Map<String, LocalDate> {
        if (rules.isEmpty()) return emptyMap()
        val found = mutableMapOf<String, LocalDate>()
        pages("users/@me/lists?maxResults=100&fields=nextPageToken,items(id)") { group ->
            val list = escape(group.getString("id"))
            pages("lists/$list/tasks?maxResults=100&showCompleted=true&showHidden=true" +
                "&showDeleted=false&completedMin=${day.minusMonths(3)}T00:00:00Z" +
                "&fields=nextPageToken,items(title,status,due)") history@{ item ->
                if (item.optString("status") != "completed") return@history
                val date = try {
                    LocalDate.parse(item.optString("due").take(10))
                } catch (_: DateTimeParseException) { return@history }
                rules.firstOrNull { it.matches(item.optString("title"), date) }?.let {
                    found[it.id] = maxOf(date, found[it.id] ?: date)
                }
            }
        }
        return found
    }

    fun complete(todo: Todo): Boolean {
        require(todo.list != Monthly.PREVIEW && todo.list != Store.DEMO_LIST)
        val path = "lists/${escape(todo.list)}/tasks/${escape(todo.id)}"
        try {
            // A queued tap belongs to one date, even if the remote ID is reused.
            val current = http.request("$path?fields=status,due,etag", null, null)
            if (!current.has("status")) throw IOException("Tarefa sem status")
            if (current.optString("due").take(10) != todo.date.toString()) return false
            if (current.optString("status") == "completed") return true
            if (current.optString("status") != "needsAction") return false
            val version = current.optString("etag")
            if (version.isBlank()) throw IOException("Tarefa sem versão")
            val result = http.request(path, JSONObject().put("status", "completed"), version)
            if (result.optString("status") != "completed") throw IOException("Conclusão não confirmada")
            return true
        } catch (e: HttpError) {
            if (e.code != 404 && e.code != 410) throw e
            return false
        }
    }
}

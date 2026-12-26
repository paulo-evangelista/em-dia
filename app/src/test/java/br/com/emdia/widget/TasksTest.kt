package br.com.emdia.widget

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class TasksTest {
    private val day = LocalDate.of(2026, 12, 25)
    private val today = Todo("x/y", "abc +", "Mandar o orçamento", day)

    @Test fun rolloverIncludesLateItems() {
        val overdue = today.copy(date = day.minusDays(3), id = "1")
        val tomorrow = today.copy(date = day.plusDays(1), id = "2")
        val all = listOf(tomorrow, today, overdue)
        assertEquals(listOf(overdue, today), all.visibleOn(day))
        assertEquals(listOf(overdue, today, tomorrow), all.visibleOn(day.plusDays(1)))
    }

    @Test fun paginationFilteringAndDates() {
        val paths = mutableListOf<String>()
        val pages = listOf(
            """{"items":[{"id":"one"}],"nextPageToken":"next+"}""",
            """{"items":[
                {"id":"x","title":"Hoje","status":"needsAction","due":"2026-12-25T00:00:00.000Z"},
                {"id":"empty","status":"needsAction"},
                {"id":"bad","status":"needsAction","due":"error"},
                {"id":"done","status":"completed","due":"2026-12-25"},
                {"id":"deleted","status":"needsAction","deleted":true,"due":"2026-12-25"},
                {"id":"hidden","status":"needsAction","hidden":true,"due":"2026-12-25"}
            ],"nextPageToken":"page/2"}""",
            """{"items":[{"id":"y","title":"Depois","status":"needsAction","due":"2026-12-26"}]}""",
            """{"items":[{"id":"two"}]}""",
            """{"items":[{"id":"x","status":"needsAction","due":"2026-12-24"}]}"""
        )
        val tasks = TasksApi { path, patch, _ ->
            assertNull(patch)
            paths.add(path)
            JSONObject(pages[paths.lastIndex])
        }.load()
        assertEquals(3, tasks.size)
        assertTrue(paths[1].contains("showCompleted=false"))
        assertTrue(paths[2].endsWith("pageToken=page%2F2"))
        assertTrue(paths[3].endsWith("pageToken=next%2B"))
        assertEquals(listOf("two/x", "one/x"), tasks.visibleOn(day).map { it.key })
        assertEquals(day, tasks.first().date)
    }

    @Test fun completedOnlyMutatesStatus() {
        TasksApi { path, patch, version ->
            if (patch == null) return@TasksApi JSONObject("""{"due":"$day","status":"needsAction","etag":"v2"}""")
            assertEquals("v2", version)
            assertEquals("lists/x%2Fy/tasks/abc%20%2B", path)
            assertEquals(1, patch.length())
            assertEquals("completed", patch.getString("status"))
            JSONObject("""{"status":"completed"}""")
        }.complete(today)
    }

    @Test fun unconfirmedWriteIsAnError() {
        assertThrows(IOException::class.java) {
            TasksApi { _, _, _ -> JSONObject() }.complete(today)
        }
    }

    @Test fun missingTaskIsAlreadyGone() {
        TasksApi { _, _, _ -> throw HttpError(404, "notFound") }.complete(today)
    }

    @Test fun forbiddenTaskIsNotAcknowledged() {
        assertThrows(HttpError::class.java) {
            TasksApi { _, _, _ -> throw HttpError(403, "forbidden") }.complete(today)
        }
    }

    @Test fun persistenceRoundTrip() {
        val tasks = listOf(today, today.copy(title = "Revisar \"proposta\"\n☕"))
        assertEquals(tasks, decode(tasks.encode()))
        assertTrue(decode("[]").isEmpty())
    }
}
